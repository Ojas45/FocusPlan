package com.focusplan.rooms;

import com.focusplan.focus.FocusProperties;
import com.focusplan.focus.FocusSessionChanged;
import com.focusplan.focus.FocusStatus;
import com.focusplan.planner.Task;
import com.focusplan.planner.TaskRepository;
import com.focusplan.rooms.RoomDtos.PresenceView;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

/**
 * What each user is focusing on, kept in Redis under {@code presence:{userId}} and expiring on its own:
 * a running session's entry lives until its planned end plus a grace period, a paused one until the
 * stale-session job would abandon it. Updated (and broadcast to the user's rooms) whenever a focus
 * session changes. If Redis is down, rooms just show nobody focusing; nothing else breaks.
 */
@Service
public class PresenceService {

    private static final Logger log = LoggerFactory.getLogger(PresenceService.class);
    /** Extra life past a session's planned end, so a slightly late "end" doesn't flicker the status. */
    static final Duration GRACE = Duration.ofMinutes(5);

    /** Stored form. {@code focusedSeconds} is as of {@code at}. */
    record Entry(String status, String taskTitle, Integer plannedMinutes, int focusedSeconds, Instant at) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final TaskRepository tasks;
    private final RoomMembers members;
    private final RoomBroadcaster broadcaster;
    private final FocusProperties focusProps;
    private final Clock clock;

    public PresenceService(StringRedisTemplate redis, ObjectMapper json, TaskRepository tasks, RoomMembers members,
            RoomBroadcaster broadcaster, FocusProperties focusProps, Clock clock) {
        this.redis = redis;
        this.json = json;
        this.tasks = tasks;
        this.members = members;
        this.broadcaster = broadcaster;
        this.focusProps = focusProps;
        this.clock = clock;
    }

    static String key(UUID userId) {
        return "presence:" + userId;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onFocusChanged(FocusSessionChanged e) {
        PresenceView view = null;
        try {
            if (e.active()) {
                Entry entry = new Entry(e.status() == FocusStatus.RUNNING ? "FOCUSING" : "PAUSED", taskTitle(e),
                        e.plannedMinutes(), e.focusedSeconds(), e.at());
                redis.opsForValue().set(key(e.userId()), json.writeValueAsString(entry), ttl(entry));
                view = view(entry, e.at());
            } else {
                redis.delete(key(e.userId()));
            }
        } catch (RuntimeException ex) {
            log.warn("Could not update presence for user {}", e.userId(), ex);
        }
        for (RoomMembers.RoomZone room : members.zonesOf(e.userId())) {
            broadcaster.send(room.roomId(), "presence", "userId", e.userId(), "presence", view);
        }
    }

    /** Current presence of each user who has one (focusing or paused). */
    public Map<UUID, PresenceView> of(Collection<UUID> userIds) {
        Map<UUID, PresenceView> result = new HashMap<>();
        if (userIds.isEmpty()) return result;
        List<UUID> ids = new ArrayList<>(userIds);
        try {
            List<String> values = redis.opsForValue().multiGet(ids.stream().map(PresenceService::key).toList());
            Instant now = clock.instant();
            for (int i = 0; i < ids.size(); i++) {
                String value = values == null ? null : values.get(i);
                if (value != null) {
                    result.put(ids.get(i), view(json.readValue(value, Entry.class), now));
                }
            }
        } catch (RuntimeException ex) {
            log.warn("Could not read presence", ex);
        }
        return result;
    }

    private Duration ttl(Entry entry) {
        if ("FOCUSING".equals(entry.status()) && entry.plannedMinutes() != null) {
            long remaining = entry.plannedMinutes() * 60L - entry.focusedSeconds();
            return Duration.ofSeconds(Math.max(0, remaining)).plus(GRACE);
        }
        return focusProps.staleAfter();
    }

    static PresenceView view(Entry e, Instant now) {
        int focused = e.focusedSeconds();
        if ("FOCUSING".equals(e.status())) {
            focused += (int) Math.max(0, Duration.between(e.at(), now).toSeconds());
        }
        Integer remaining = e.plannedMinutes() == null ? null : Math.max(0, e.plannedMinutes() * 60 - focused);
        return new PresenceView(e.status(), e.taskTitle(), e.plannedMinutes(), remaining, focused, now);
    }

    private String taskTitle(FocusSessionChanged e) {
        return e.taskId() == null ? null : tasks.findById(e.taskId()).map(Task::getTitle).orElse(null);
    }
}
