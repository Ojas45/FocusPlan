package com.focusplan.rooms;

import com.focusplan.common.error.ApiException;
import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.focus.FocusDtos.SessionResponse;
import com.focusplan.focus.FocusDtos.StartSessionRequest;
import com.focusplan.focus.FocusService;
import com.focusplan.rooms.RoomDtos.StartTimerRequest;
import com.focusplan.rooms.RoomDtos.TimerView;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * A room's shared Pomodoro. The server is the source of truth: the state lives in Redis
 * ({@code timer:{roomId}}, with a version for compare-and-set), a scheduled task moves it from focus to
 * break to the next round at each phase's end, and every change is broadcast to the room. Clients only
 * count down to {@code phaseEndsAt}.
 *
 * <p>Members who join the timer get a real focus session for each focus phase (started and ended by
 * the server), so group focus shows in their stats, streaks and the leaderboard. The participant list
 * ({@code timer-participants:{roomId}}) maps user id to the session the timer started, or "".
 *
 * <p>The owner can pause the timer for everyone: the phase stops moving and participants' focus sessions
 * pause too, so paused time never counts as focus. Resuming moves the phase's end later by the length of
 * the pause. A timer left paused for {@link #MAX_PAUSE} is stopped.
 *
 * <p>Several instances are safe: only the one whose compare-and-set wins performs a transition. A sweep
 * every 30 seconds catches transitions missed while no instance was running.
 */
@Service
public class RoomTimerService {

    private static final Logger log = LoggerFactory.getLogger(RoomTimerService.class);
    static final String FOCUS = "FOCUS";
    static final String BREAK = "BREAK";
    /** A timer paused this long is stopped, so a forgotten one doesn't linger. */
    static final Duration MAX_PAUSE = Duration.ofHours(2);

    /** Writes the new state only if the version is still the one we read ("0" = no timer yet). */
    private static final RedisScript<Long> COMPARE_AND_SET = RedisScript.of("""
            local current = redis.call('HGET', KEYS[1], 'v')
            if (current == false and ARGV[1] == '0') or current == ARGV[1] then
              redis.call('HSET', KEYS[1], 'v', ARGV[2], 's', ARGV[3])
              redis.call('PEXPIRE', KEYS[1], ARGV[4])
              return 1
            end
            return 0
            """, Long.class);

    /** {@code pausedAt} is null while the timer runs. */
    record State(String phase, int round, int rounds, int focusMinutes, int breakMinutes,
            Instant phaseStartedAt, Instant phaseEndsAt, Instant pausedAt) {

        boolean paused() {
            return pausedAt != null;
        }

        State pause(Instant now) {
            return new State(phase, round, rounds, focusMinutes, breakMinutes, phaseStartedAt, phaseEndsAt, now);
        }

        /** Running again, with the phase moved later by however long it was paused. */
        State resume(Instant now) {
            Duration paused = Duration.between(pausedAt, now);
            return new State(phase, round, rounds, focusMinutes, breakMinutes, phaseStartedAt.plus(paused),
                    phaseEndsAt.plus(paused), null);
        }

        /** Seconds left in this phase as of {@code now}; frozen while paused. */
        long secondsLeft(Instant now) {
            return Math.max(0, Duration.between(paused() ? pausedAt : now, phaseEndsAt).toSeconds());
        }

        /** The next state once this phase is over, or null when the last focus round has finished. */
        State next() {
            if (FOCUS.equals(phase)) {
                return round >= rounds ? null
                        : new State(BREAK, round, rounds, focusMinutes, breakMinutes, phaseEndsAt,
                                phaseEndsAt.plus(Duration.ofMinutes(breakMinutes)), null);
            }
            return new State(FOCUS, round + 1, rounds, focusMinutes, breakMinutes, phaseEndsAt,
                    phaseEndsAt.plus(Duration.ofMinutes(focusMinutes)), null);
        }

        /** How long the keys must outlive this state: the rest of the timer (plus any pause allowed) and an hour. */
        Duration keepFor(Instant now) {
            long phasesLeft = (long) (rounds - round) * (focusMinutes + breakMinutes);
            Duration rest = Duration.ofSeconds(secondsLeft(now)).plusMinutes(phasesLeft).plusHours(1);
            return paused() ? rest.plus(MAX_PAUSE) : rest;
        }
    }

    record Versioned(State state, long version) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final RoomAccess access;
    private final FocusService focus;
    private final RoomBroadcaster broadcaster;
    private final TaskScheduler scheduler;
    private final Clock clock;

    public RoomTimerService(StringRedisTemplate redis, ObjectMapper json, RoomAccess access, FocusService focus,
            RoomBroadcaster broadcaster, @Qualifier("taskScheduler") TaskScheduler scheduler, Clock clock) {
        this.redis = redis;
        this.json = json;
        this.access = access;
        this.focus = focus;
        this.broadcaster = broadcaster;
        this.scheduler = scheduler;
        this.clock = clock;
    }

    static String key(UUID roomId) {
        return "timer:" + roomId;
    }

    static String participantsKey(UUID roomId) {
        return "timer-participants:" + roomId;
    }

    // ---- Commands ----------------------------------------------------------------------------------

    /** The owner starts the timer; they take part in it themselves. */
    public TimerView start(UUID userId, UUID roomId, StartTimerRequest request) {
        access.requireOwner(userId, roomId);
        Instant now = clock.instant();
        State state = new State(FOCUS, 1, request.rounds(), request.focusMinutes(), request.breakMinutes(), now,
                now.plus(Duration.ofMinutes(request.focusMinutes())), null);
        if (!compareAndSet(roomId, 0, 1, state, now)) {
            throw new ConflictException("A timer is already running in this room");
        }
        redis.delete(participantsKey(roomId));
        redis.opsForHash().put(participantsKey(roomId), userId.toString(), "");
        redis.expire(participantsKey(roomId), state.keepFor(now));
        startSessions(roomId, state, now);
        schedule(roomId, state.phaseEndsAt());
        TimerView view = view(roomId, new Versioned(state, 1), now);
        broadcaster.send(roomId, "timer", "event", "focus-started", "timer", view);
        return view;
    }

    /** The owner stops the timer early; running timer sessions end (and count) as they are. */
    public void stop(UUID userId, UUID roomId) {
        access.requireOwner(userId, roomId);
        if (load(roomId) == null) {
            throw new ResourceNotFoundException("No timer is running in this room");
        }
        endSessions(roomId);
        redis.delete(List.of(key(roomId), participantsKey(roomId)));
        broadcaster.send(roomId, "timer", "event", "stopped", "timer", null);
    }

    /** The owner pauses the timer for everyone; participants' focus sessions pause with it. */
    public TimerView pause(UUID userId, UUID roomId) {
        access.requireOwner(userId, roomId);
        Versioned v = requireTimer(roomId);
        Instant now = clock.instant();
        if (v.state().paused()) throw new ConflictException("The timer is already paused");
        if (!now.isBefore(v.state().phaseEndsAt())) throw new ConflictException("This phase has just ended; try again");
        State paused = v.state().pause(now);
        if (!compareAndSet(roomId, v.version(), v.version() + 1, paused, now)) {
            throw new ConflictException("The timer just changed; try again");
        }
        redis.expire(participantsKey(roomId), paused.keepFor(now));
        forEachSession(roomId, focus::pause);
        TimerView view = view(roomId, new Versioned(paused, v.version() + 1), now);
        broadcaster.send(roomId, "timer", "event", "paused", "timer", view);
        return view;
    }

    /** The owner resumes a paused timer; the phase ends that much later and sessions carry on. */
    public TimerView resume(UUID userId, UUID roomId) {
        access.requireOwner(userId, roomId);
        Versioned v = requireTimer(roomId);
        Instant now = clock.instant();
        if (!v.state().paused()) throw new ConflictException("The timer isn't paused");
        State running = v.state().resume(now);
        if (!compareAndSet(roomId, v.version(), v.version() + 1, running, now)) {
            throw new ConflictException("The timer just changed; try again");
        }
        redis.expire(participantsKey(roomId), running.keepFor(now));
        if (FOCUS.equals(running.phase())) {
            forEachSession(roomId, focus::resume);
            startSessionsForNewcomers(roomId, running, now);
        }
        schedule(roomId, running.phaseEndsAt());
        TimerView view = view(roomId, new Versioned(running, v.version() + 1), now);
        broadcaster.send(roomId, "timer", "event", "resumed", "timer", view);
        return view;
    }

    /**
     * A member joins the running timer. During a focus phase this starts their focus session for the
     * rest of the phase right away; during a break, at the next focus phase.
     */
    public TimerView join(UUID userId, UUID roomId) {
        access.requireMember(userId, roomId);
        Versioned v = requireTimer(roomId);
        Instant now = clock.instant();
        String member = userId.toString();
        if (!redis.opsForHash().hasKey(participantsKey(roomId), member)) {
            redis.opsForHash().put(participantsKey(roomId), member, "");
            // While paused, their session starts when the owner resumes.
            if (FOCUS.equals(v.state().phase()) && !v.state().paused()) {
                try {
                    redis.opsForHash().put(participantsKey(roomId), member, startSession(userId, v.state(), now));
                } catch (ConflictException e) {
                    redis.opsForHash().delete(participantsKey(roomId), member);
                    throw new ConflictException("End your own focus session before joining the room's timer");
                }
            }
        }
        TimerView view = view(roomId, v, now);
        broadcaster.send(roomId, "timer", "event", "updated", "timer", view);
        return view;
    }

    /** A member stops taking part; their current timer session ends now. */
    public TimerView leave(UUID userId, UUID roomId) {
        access.requireMember(userId, roomId);
        Versioned v = requireTimer(roomId);
        removeParticipant(roomId, userId);
        TimerView view = view(roomId, v, clock.instant());
        broadcaster.send(roomId, "timer", "event", "updated", "timer", view);
        return view;
    }

    /** Null when no timer is running. */
    public TimerView current(UUID roomId) {
        Versioned v = load(roomId);
        return v == null ? null : view(roomId, v, clock.instant());
    }

    // ---- Called by rooms ---------------------------------------------------------------------------

    void memberLeft(UUID roomId, UUID userId) {
        try {
            Versioned v = load(roomId);
            if (v != null && removeParticipant(roomId, userId)) {
                broadcaster.send(roomId, "timer", "event", "updated", "timer", view(roomId, v, clock.instant()));
            }
        } catch (RuntimeException e) {
            log.warn("Could not remove user {} from the timer of room {}", userId, roomId, e);
        }
    }

    void roomDeleted(UUID roomId) {
        try {
            endSessions(roomId);
            redis.delete(List.of(key(roomId), participantsKey(roomId)));
        } catch (RuntimeException e) {
            log.warn("Could not clear the timer of room {}", roomId, e);
        }
    }

    // ---- Phase transitions -------------------------------------------------------------------------

    /**
     * Moves the timer on if its phase has ended by {@code now}, catching up over several phases if
     * needed (e.g. after downtime). Safe to call any time, from any instance.
     */
    public void advanceIfDue(UUID roomId, Instant now) {
        while (true) {
            Versioned v = load(roomId);
            if (v == null) return;
            if (v.state().paused()) {
                stopIfPausedTooLong(roomId, v, now);
                return;
            }
            if (now.isBefore(v.state().phaseEndsAt())) return;
            State next = v.state().next();
            if (next == null) {
                if (!deleteIfVersion(roomId, v.version())) return;
                endSessions(roomId);
                redis.delete(participantsKey(roomId));
                broadcaster.send(roomId, "timer", "event", "finished", "timer", null);
                return;
            }
            if (!compareAndSet(roomId, v.version(), v.version() + 1, next, now)) return;
            redis.expire(participantsKey(roomId), next.keepFor(now));
            Versioned nv = new Versioned(next, v.version() + 1);
            boolean current = now.isBefore(next.phaseEndsAt());
            if (!FOCUS.equals(next.phase())) {
                endSessions(roomId);
            } else if (current) {
                // A focus phase that already ended while we were catching up gets no sessions.
                startSessions(roomId, next, now);
            }
            if (current) {
                schedule(roomId, next.phaseEndsAt());
                String event = FOCUS.equals(next.phase()) ? "focus-started" : "break-started";
                broadcaster.send(roomId, "timer", "event", event, "timer", view(roomId, nv, now));
            }
        }
    }

    private void stopIfPausedTooLong(UUID roomId, Versioned v, Instant now) {
        if (Duration.between(v.state().pausedAt(), now).compareTo(MAX_PAUSE) < 0) return;
        if (!deleteIfVersion(roomId, v.version())) return;
        endSessions(roomId);
        redis.delete(participantsKey(roomId));
        broadcaster.send(roomId, "timer", "event", "stopped", "timer", null);
    }

    @Scheduled(cron = "${app.rooms.timer-sweep-cron:*/30 * * * * *}", zone = "UTC")
    public void sweep() {
        Instant now = clock.instant();
        for (UUID roomId : timerRooms()) {
            try {
                advanceIfDue(roomId, now);
            } catch (RuntimeException e) {
                log.warn("Timer sweep failed for room {}", roomId, e);
            }
        }
    }

    /** After a restart, put every running timer back on the schedule. */
    @EventListener(ApplicationReadyEvent.class)
    public void rescheduleAll() {
        try {
            for (UUID roomId : timerRooms()) {
                Versioned v = load(roomId);
                if (v != null && !v.state().paused()) schedule(roomId, v.state().phaseEndsAt());
            }
        } catch (RuntimeException e) {
            log.warn("Could not reschedule room timers; the sweep will catch up", e);
        }
    }

    // ---- Internals ---------------------------------------------------------------------------------

    private void schedule(UUID roomId, Instant at) {
        scheduler.schedule(() -> {
            try {
                advanceIfDue(roomId, clock.instant());
            } catch (RuntimeException e) {
                log.warn("Timer step failed for room {}; the sweep will retry", roomId, e);
            }
        }, at);
    }

    private void startSessions(UUID roomId, State state, Instant now) {
        for (Map.Entry<Object, Object> p : redis.opsForHash().entries(participantsKey(roomId)).entrySet()) {
            UUID userId = UUID.fromString((String) p.getKey());
            try {
                redis.opsForHash().put(participantsKey(roomId), p.getKey(), startSession(userId, state, now));
            } catch (ApiException e) {
                // Already focusing on their own, or the account is gone: skip them this round.
                log.debug("Not starting a timer session for user {}: {}", userId, e.getMessage());
            }
        }
    }

    private String startSession(UUID userId, State state, Instant now) {
        long seconds = Math.max(60, Duration.between(now, state.phaseEndsAt()).toSeconds());
        int minutes = (int) Math.ceil(seconds / 60.0);
        SessionResponse session = focus.start(userId, new StartSessionRequest(null, minutes));
        return session.id().toString();
    }

    /** Starts sessions for participants who joined while the timer was paused. */
    private void startSessionsForNewcomers(UUID roomId, State state, Instant now) {
        for (Map.Entry<Object, Object> p : redis.opsForHash().entries(participantsKey(roomId)).entrySet()) {
            if (!"".equals(p.getValue())) continue;
            UUID userId = UUID.fromString((String) p.getKey());
            try {
                redis.opsForHash().put(participantsKey(roomId), p.getKey(), startSession(userId, state, now));
            } catch (ApiException e) {
                log.debug("Not starting a timer session for user {}: {}", userId, e.getMessage());
            }
        }
    }

    /** Applies a focus action to every participant's timer session, skipping any they changed themselves. */
    private void forEachSession(UUID roomId, BiFunction<UUID, UUID, ?> action) {
        for (Map.Entry<Object, Object> p : redis.opsForHash().entries(participantsKey(roomId)).entrySet()) {
            String sessionId = (String) p.getValue();
            if (sessionId == null || sessionId.isEmpty()) continue;
            try {
                action.apply(UUID.fromString((String) p.getKey()), UUID.fromString(sessionId));
            } catch (ApiException e) {
                // Already paused, resumed or ended by them.
            }
        }
    }

    private void endSessions(UUID roomId) {
        for (Map.Entry<Object, Object> p : redis.opsForHash().entries(participantsKey(roomId)).entrySet()) {
            endSession(UUID.fromString((String) p.getKey()), (String) p.getValue());
            redis.opsForHash().put(participantsKey(roomId), p.getKey(), "");
        }
    }

    private void endSession(UUID userId, String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) return;
        try {
            focus.end(userId, UUID.fromString(sessionId));
        } catch (ApiException e) {
            // They ended it themselves already.
        }
    }

    /** True if they were taking part. */
    private boolean removeParticipant(UUID roomId, UUID userId) {
        Object sessionId = redis.opsForHash().get(participantsKey(roomId), userId.toString());
        if (sessionId == null) return false;
        redis.opsForHash().delete(participantsKey(roomId), userId.toString());
        endSession(userId, (String) sessionId);
        return true;
    }

    private Versioned requireTimer(UUID roomId) {
        Versioned v = load(roomId);
        if (v == null) throw new ResourceNotFoundException("No timer is running in this room");
        return v;
    }

    Versioned load(UUID roomId) {
        List<Object> fields = redis.opsForHash().multiGet(key(roomId), List.of("v", "s"));
        if (fields.get(0) == null || fields.get(1) == null) return null;
        return new Versioned(json.readValue((String) fields.get(1), State.class), Long.parseLong((String) fields.get(0)));
    }

    private boolean compareAndSet(UUID roomId, long expected, long next, State state, Instant now) {
        Long ok = redis.execute(COMPARE_AND_SET, List.of(key(roomId)), Long.toString(expected), Long.toString(next),
                json.writeValueAsString(state), Long.toString(state.keepFor(now).toMillis()));
        return ok != null && ok == 1;
    }

    private boolean deleteIfVersion(UUID roomId, long version) {
        Long ok = redis.execute(RedisScript.of("""
                if redis.call('HGET', KEYS[1], 'v') == ARGV[1] then return redis.call('DEL', KEYS[1]) end
                return 0
                """, Long.class), List.of(key(roomId)), Long.toString(version));
        return ok != null && ok == 1;
    }

    private List<UUID> timerRooms() {
        List<UUID> ids = new ArrayList<>();
        try (Cursor<String> keys = redis.scan(ScanOptions.scanOptions().match("timer:*").count(200).build())) {
            keys.forEachRemaining(k -> ids.add(UUID.fromString(k.substring("timer:".length()))));
        }
        return ids;
    }

    private TimerView view(UUID roomId, Versioned v, Instant now) {
        State s = v.state();
        List<UUID> participants = redis.opsForHash().keys(participantsKey(roomId)).stream()
                .map(k -> UUID.fromString((String) k)).sorted().toList();
        return new TimerView(s.phase(), s.round(), s.rounds(), s.focusMinutes(), s.breakMinutes(), s.phaseStartedAt(),
                s.phaseEndsAt(), (int) s.secondsLeft(now), s.paused(), participants, now);
    }
}
