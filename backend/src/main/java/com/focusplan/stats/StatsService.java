package com.focusplan.stats;

import com.focusplan.common.error.BadRequestException;
import com.focusplan.focus.FocusService;
import com.focusplan.stats.StatsDtos.DayFocus;
import com.focusplan.stats.StatsDtos.GoalFocus;
import com.focusplan.stats.StatsDtos.StreakStats;
import com.focusplan.stats.StatsDtos.TodayStats;
import com.focusplan.stats.StatsDtos.WeekStats;
import com.focusplan.user.UserService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only aggregates, each answered by one SQL query. Focus time is attributed to the user's local
 * day the session started on, and only COMPLETED sessions count (abandoned ones never do).
 */
@Service
public class StatsService {

    public static final int STREAK_THRESHOLD_MINUTES = 25;

    private final JdbcClient jdbc;
    private final UserService users;
    private final FocusService focus;
    private final Clock clock;

    public StatsService(JdbcClient jdbc, UserService users, FocusService focus, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.focus = focus;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TodayStats today(UUID userId) {
        ZoneId zone = users.zoneOf(userId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant dayStart = today.atStartOfDay(zone).toInstant();
        Instant dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant();

        TodayRow row = jdbc.sql("""
                SELECT
                  (SELECT COALESCE(SUM(estimated_minutes), 0) FROM tasks
                    WHERE user_id = :userId AND planned_date = :today AND status <> 'SKIPPED')            AS planned,
                  (SELECT COUNT(*) FILTER (WHERE status = 'DONE') FROM tasks
                    WHERE user_id = :userId AND planned_date = :today)                                    AS done,
                  (SELECT COUNT(*) FILTER (WHERE status <> 'SKIPPED') FROM tasks
                    WHERE user_id = :userId AND planned_date = :today)                                    AS total,
                  (SELECT COALESCE(SUM(EXTRACT(EPOCH FROM (LEAST(end_at, :dayEnd) - GREATEST(start_at, :dayStart)))), 0)
                     FROM time_blocks
                    WHERE user_id = :userId AND start_at < :dayEnd AND end_at > :dayStart)                AS scheduled_seconds,
                  (SELECT COALESCE(SUM(focused_seconds), 0) FROM focus_sessions
                    WHERE user_id = :userId AND status = 'COMPLETED'
                      AND started_at >= :dayStart AND started_at < :dayEnd)                               AS focus_seconds,
                  (SELECT COUNT(*) FROM focus_sessions
                    WHERE user_id = :userId AND status = 'COMPLETED'
                      AND started_at >= :dayStart AND started_at < :dayEnd)                               AS sessions
                """)
                .param("userId", userId)
                .param("today", today)
                .param("dayStart", Timestamp.from(dayStart))
                .param("dayEnd", Timestamp.from(dayEnd))
                .query((rs, n) -> new TodayRow(rs.getInt("planned"), rs.getInt("done"), rs.getInt("total"),
                        rs.getLong("scheduled_seconds"), rs.getLong("focus_seconds"), rs.getInt("sessions")))
                .single();

        // Count the session in progress too, so the number moves while the user is focusing.
        long liveSeconds = focus.current(userId)
                .filter(s -> !s.startedAt().isBefore(dayStart))
                .map(s -> (long) s.focusedSeconds())
                .orElse(0L);
        return new TodayStats(today, row.planned(), (int) (row.scheduledSeconds() / 60),
                (int) ((row.focusSeconds() + liveSeconds) / 60), row.sessions(), row.done(), row.total());
    }

    private record TodayRow(int planned, int done, int total, long scheduledSeconds, long focusSeconds, int sessions) {}

    /** Seven days starting {@code start} (default: this week's Monday in the user's time zone). */
    @Transactional(readOnly = true)
    public WeekStats week(UUID userId, LocalDate start) {
        ZoneId zone = users.zoneOf(userId);
        LocalDate first = start != null
                ? start
                : clock.instant().atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (first.getYear() < 2000 || first.getYear() > 2100) {
            throw new BadRequestException("'start' is out of range");
        }
        LocalDate last = first.plusDays(6);
        String tz = zone.getId();

        List<DayFocus> days = jdbc.sql("""
                SELECT d::date AS day, COALESCE(SUM(s.focused_seconds), 0) / 60 AS minutes
                  FROM generate_series(CAST(:first AS date), CAST(:last AS date), INTERVAL '1 day') AS d
                  LEFT JOIN focus_sessions s
                    ON s.user_id = :userId
                   AND s.status = 'COMPLETED'
                   AND s.started_at >= (d::date)::timestamp AT TIME ZONE :tz
                   AND s.started_at <  (d::date + 1)::timestamp AT TIME ZONE :tz
                 GROUP BY d
                 ORDER BY d
                """)
                .param("first", first).param("last", last).param("userId", userId).param("tz", tz)
                .query((rs, n) -> new DayFocus(rs.getObject("day", LocalDate.class), rs.getInt("minutes")))
                .list();

        List<GoalFocus> goals = jdbc.sql("""
                SELECT g.id AS goal_id, g.title, g.color, SUM(s.focused_seconds) / 60 AS minutes
                  FROM focus_sessions s
                  LEFT JOIN tasks t ON t.id = s.task_id
                  LEFT JOIN goals g ON g.id = t.goal_id
                 WHERE s.user_id = :userId
                   AND s.status = 'COMPLETED'
                   AND s.started_at >= CAST(:first AS date)::timestamp AT TIME ZONE :tz
                   AND s.started_at <  (CAST(:last AS date) + 1)::timestamp AT TIME ZONE :tz
                 GROUP BY g.id, g.title, g.color
                HAVING SUM(s.focused_seconds) >= 60
                 ORDER BY minutes DESC, g.title NULLS LAST
                """)
                .param("first", first).param("last", last).param("userId", userId).param("tz", tz)
                .query((rs, n) -> new GoalFocus(rs.getObject("goal_id", UUID.class), rs.getString("title"),
                        rs.getString("color"), rs.getInt("minutes")))
                .list();

        int total = days.stream().mapToInt(DayFocus::focusMinutes).sum();
        return new WeekStats(first, last, total, days, goals);
    }

    /**
     * Current and longest run of consecutive qualifying days, via gaps-and-islands: consecutive dates minus
     * their row number are equal within a run. The current streak survives until the end of today, so a
     * run that ended yesterday still counts as current.
     */
    @Transactional(readOnly = true)
    public StreakStats streak(UUID userId) {
        ZoneId zone = users.zoneOf(userId);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        return jdbc.sql("""
                WITH days AS (
                    SELECT (started_at AT TIME ZONE :tz)::date AS day
                      FROM focus_sessions
                     WHERE user_id = :userId AND status = 'COMPLETED'
                     GROUP BY 1
                    HAVING SUM(focused_seconds) >= :thresholdSeconds
                ), runs AS (
                    SELECT MAX(day) AS last_day, COUNT(*) AS length
                      FROM (SELECT day, day - CAST(ROW_NUMBER() OVER (ORDER BY day) AS integer) AS run_key FROM days) r
                     GROUP BY run_key
                )
                SELECT COALESCE(MAX(length), 0)                                              AS longest,
                       COALESCE(MAX(length) FILTER (WHERE last_day >= CAST(:today AS date) - 1), 0) AS current,
                       COALESCE(BOOL_OR(last_day = CAST(:today AS date)), FALSE)              AS today_counts
                  FROM runs
                """)
                .param("tz", zone.getId())
                .param("userId", userId)
                .param("thresholdSeconds", STREAK_THRESHOLD_MINUTES * 60)
                .param("today", today)
                .query((rs, n) -> new StreakStats(rs.getInt("current"), rs.getInt("longest"),
                        STREAK_THRESHOLD_MINUTES, rs.getBoolean("today_counts")))
                .single();
    }
}
