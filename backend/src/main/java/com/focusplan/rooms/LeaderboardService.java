package com.focusplan.rooms;

import com.focusplan.focus.FocusSessionChanged;
import com.focusplan.focus.FocusStatus;
import com.focusplan.rooms.RoomDtos.Leaderboard;
import com.focusplan.rooms.RoomDtos.LeaderboardEntry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Weekly leaderboards: a Redis sorted set per room and week, {@code lb:{roomId}:{weekStart}}, scoring
 * each member by seconds of completed focus in sessions that started that week (Monday to Sunday in
 * the room's time zone). Scores are always written as absolute totals computed in Postgres, so
 * updates are idempotent and a lost key (Redis restart, expiry) is simply rebuilt on the next read.
 */
@Service
public class LeaderboardService {

    private static final Logger log = LoggerFactory.getLogger(LeaderboardService.class);
    /** Keep a finished week around for a while, for "last week" views. */
    static final Duration KEEP_AFTER_WEEK = Duration.ofDays(14);

    private final StringRedisTemplate redis;
    private final JdbcClient jdbc;
    private final RoomMembers members;
    private final RoomRepository rooms;
    private final RoomBroadcaster broadcaster;
    private final Clock clock;

    public LeaderboardService(StringRedisTemplate redis, JdbcClient jdbc, RoomMembers members, RoomRepository rooms,
            RoomBroadcaster broadcaster, Clock clock) {
        this.redis = redis;
        this.jdbc = jdbc;
        this.members = members;
        this.rooms = rooms;
        this.broadcaster = broadcaster;
        this.clock = clock;
    }

    static String key(UUID roomId, LocalDate weekStart) {
        return "lb:" + roomId + ":" + weekStart;
    }

    static LocalDate weekStartOf(Instant instant, ZoneId zone) {
        return instant.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public LocalDate currentWeek(ZoneId zone) {
        return weekStartOf(clock.instant(), zone);
    }

    /** The room's leaderboard for a week, highest first; members with no focus yet are listed with 0. */
    public Leaderboard get(UUID roomId, ZoneId zone, LocalDate weekStart) {
        List<RoomMembers.Member> roster = members.list(roomId);
        Map<UUID, Integer> seconds = scores(roomId, zone, weekStart, roster);
        List<LeaderboardEntry> entries = roster.stream()
                .map(m -> new LeaderboardEntry(m.userId(), m.name(), seconds.getOrDefault(m.userId(), 0) / 60))
                .sorted(Comparator.comparingInt(LeaderboardEntry::focusMinutes).reversed()
                        .thenComparing(LeaderboardEntry::name))
                .toList();
        return new Leaderboard(weekStart, entries);
    }

    /** A completed session updates the leaderboards of every room its owner is in. */
    @TransactionalEventListener(fallbackExecution = true)
    public void onFocusChanged(FocusSessionChanged e) {
        if (e.status() != FocusStatus.COMPLETED) return;
        for (RoomMembers.RoomZone room : members.zonesOf(e.userId())) {
            LocalDate week = weekStartOf(e.startedAt(), room.zone());
            try {
                String key = key(room.roomId(), week);
                if (Boolean.TRUE.equals(redis.hasKey(key))) {
                    long total = totals(Set.of(e.userId()), room.zone(), week).getOrDefault(e.userId(), 0);
                    redis.opsForZSet().add(key, e.userId().toString(), total);
                }
            } catch (RuntimeException ex) {
                log.warn("Could not update leaderboard of room {}", room.roomId(), ex);
            }
            if (week.equals(currentWeek(room.zone()))) {
                broadcast(room.roomId(), room.zone());
            }
        }
    }

    /** Someone joined: give them their score for this week right away (if the board is cached). */
    void memberJoined(UUID roomId, ZoneId zone, UUID userId) {
        LocalDate week = currentWeek(zone);
        try {
            String key = key(roomId, week);
            if (Boolean.TRUE.equals(redis.hasKey(key))) {
                redis.opsForZSet().add(key, userId.toString(), totals(Set.of(userId), zone, week).getOrDefault(userId, 0));
            }
        } catch (RuntimeException ex) {
            log.warn("Could not update leaderboard of room {}", roomId, ex);
        }
    }

    void memberLeft(UUID roomId, ZoneId zone, UUID userId) {
        try {
            redis.opsForZSet().remove(key(roomId, currentWeek(zone)), userId.toString());
        } catch (RuntimeException ex) {
            log.warn("Could not update leaderboard of room {}", roomId, ex);
        }
    }

    void broadcast(UUID roomId, ZoneId zone) {
        broadcaster.send(roomId, "leaderboard", "leaderboard", get(roomId, zone, currentWeek(zone)));
    }

    void broadcast(UUID roomId) {
        rooms.findById(roomId).ifPresent(r -> broadcast(roomId, r.zone()));
    }

    private Map<UUID, Integer> scores(UUID roomId, ZoneId zone, LocalDate weekStart, List<RoomMembers.Member> roster) {
        String key = key(roomId, weekStart);
        try {
            Set<TypedTuple<String>> cached = Boolean.TRUE.equals(redis.hasKey(key))
                    ? redis.opsForZSet().rangeWithScores(key, 0, -1)
                    : null;
            if (cached != null) {
                Map<UUID, Integer> result = new HashMap<>();
                for (TypedTuple<String> t : cached) {
                    if (t.getValue() != null && t.getScore() != null) {
                        result.put(UUID.fromString(t.getValue()), t.getScore().intValue());
                    }
                }
                return result;
            }
        } catch (RuntimeException ex) {
            log.warn("Could not read leaderboard of room {}; computing it from the database", roomId, ex);
            return totals(roster.stream().map(RoomMembers.Member::userId).collect(Collectors.toSet()), zone, weekStart);
        }
        // Not cached: compute every member's total once and store it.
        Set<UUID> ids = roster.stream().map(RoomMembers.Member::userId).collect(Collectors.toSet());
        Map<UUID, Integer> totals = totals(ids, zone, weekStart);
        try {
            Set<TypedTuple<String>> tuples = ids.stream()
                    .map(id -> TypedTuple.of(id.toString(), (double) totals.getOrDefault(id, 0)))
                    .collect(Collectors.toSet());
            if (!tuples.isEmpty()) {
                redis.opsForZSet().add(key, tuples);
                redis.expireAt(key, weekStart.plusDays(7).atStartOfDay(zone).toInstant().plus(KEEP_AFTER_WEEK));
            }
        } catch (RuntimeException ex) {
            log.warn("Could not cache leaderboard of room {}", roomId, ex);
        }
        return totals;
    }

    /** Seconds of completed focus per user, in sessions started during the week. One query. */
    Map<UUID, Integer> totals(Set<UUID> userIds, ZoneId zone, LocalDate weekStart) {
        if (userIds.isEmpty()) return Map.of();
        Instant from = weekStart.atStartOfDay(zone).toInstant();
        Instant to = weekStart.plusDays(7).atStartOfDay(zone).toInstant();
        record Row(UUID userId, int seconds) {}
        return jdbc.sql("""
                SELECT user_id, COALESCE(SUM(focused_seconds), 0) AS seconds
                  FROM focus_sessions
                 WHERE user_id IN (:ids) AND status = 'COMPLETED' AND started_at >= :from AND started_at < :to
                 GROUP BY user_id
                """).param("ids", userIds).param("from", Timestamp.from(from)).param("to", Timestamp.from(to))
                .query((rs, i) -> new Row(rs.getObject("user_id", UUID.class), rs.getInt("seconds")))
                .list().stream().collect(Collectors.toMap(Row::userId, Row::seconds, Integer::sum, HashMap::new));
    }
}
