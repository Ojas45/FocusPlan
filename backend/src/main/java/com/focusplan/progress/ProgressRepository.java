package com.focusplan.progress;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for the progress read models. Every write is an upsert or an insert-if-absent, so replays are harmless. */
@Repository
public class ProgressRepository {

    private final JdbcClient jdbc;

    public ProgressRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean userExists(UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :id)").param("id", userId)
                .query(Boolean.class).single();
    }

    /** Creates the user's progress row if needed and locks it, so one user's events are applied one at a time. */
    public int lockProgress(UUID userId) {
        jdbc.sql("INSERT INTO user_progress (user_id) VALUES (:id) ON CONFLICT DO NOTHING").param("id", userId).update();
        return jdbc.sql("SELECT xp FROM user_progress WHERE user_id = :id FOR UPDATE").param("id", userId)
                .query(Integer.class).single();
    }

    public int focusSecondsOn(UUID userId, LocalDate day) {
        return jdbc.sql("SELECT COALESCE((SELECT focus_seconds FROM user_daily_stats WHERE user_id = :id AND day = :day), 0)")
                .param("id", userId).param("day", day).query(Integer.class).single();
    }

    public void addDaily(UUID userId, LocalDate day, int focusSeconds, int sessions, int tasksCompleted, int tasksMissed) {
        jdbc.sql("""
                INSERT INTO user_daily_stats (user_id, day, focus_seconds, sessions, tasks_completed, tasks_missed)
                VALUES (:id, :day, :focus, :sessions, :done, :missed)
                ON CONFLICT (user_id, day) DO UPDATE
                   SET focus_seconds   = user_daily_stats.focus_seconds + EXCLUDED.focus_seconds,
                       sessions        = user_daily_stats.sessions + EXCLUDED.sessions,
                       tasks_completed = user_daily_stats.tasks_completed + EXCLUDED.tasks_completed,
                       tasks_missed    = user_daily_stats.tasks_missed + EXCLUDED.tasks_missed
                """)
                .param("id", userId).param("day", day).param("focus", focusSeconds).param("sessions", sessions)
                .param("done", tasksCompleted).param("missed", tasksMissed)
                .update();
    }

    /** Grants XP once per {@code source}. @return false if that source had already paid out */
    public boolean award(UUID userId, String source, int amount, LocalDate day) {
        if (amount <= 0) {
            return false;
        }
        int inserted = jdbc.sql("""
                INSERT INTO xp_awards (user_id, source, amount, day) VALUES (:id, :source, :amount, :day)
                ON CONFLICT DO NOTHING
                """)
                .param("id", userId).param("source", source).param("amount", amount).param("day", day).update();
        if (inserted == 0) {
            return false;
        }
        jdbc.sql("""
                INSERT INTO user_daily_stats (user_id, day, xp) VALUES (:id, :day, :amount)
                ON CONFLICT (user_id, day) DO UPDATE SET xp = user_daily_stats.xp + EXCLUDED.xp
                """)
                .param("id", userId).param("day", day).param("amount", amount).update();
        return true;
    }

    public int totalXp(UUID userId) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_awards WHERE user_id = :id").param("id", userId)
                .query(Integer.class).single();
    }

    public List<LocalDate> qualifyingDays(UUID userId) {
        return jdbc.sql("""
                SELECT day FROM user_daily_stats
                 WHERE user_id = :id AND focus_seconds >= :threshold
                 ORDER BY day
                """)
                .param("id", userId).param("threshold", StreakCalculator.THRESHOLD_MINUTES * 60)
                .query(LocalDate.class).list();
    }

    public record Totals(int sessions, int focusMinutes, int tasksCompleted, int bestDayMinutes, int activeDays) {}

    public Totals totals(UUID userId) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(sessions), 0)                 AS sessions,
                       COALESCE(SUM(focus_seconds), 0) / 60       AS focus_minutes,
                       COALESCE(SUM(tasks_completed), 0)          AS tasks_completed,
                       COALESCE(MAX(focus_seconds), 0) / 60       AS best_day_minutes,
                       COUNT(*) FILTER (WHERE focus_seconds > 0)  AS active_days
                  FROM user_daily_stats WHERE user_id = :id
                """)
                .param("id", userId)
                .query((rs, n) -> new Totals(rs.getInt("sessions"), rs.getInt("focus_minutes"),
                        rs.getInt("tasks_completed"), rs.getInt("best_day_minutes"), rs.getInt("active_days")))
                .single();
    }

    public void saveSnapshot(UUID userId, int xp, StreakCalculator.Streak streak, Instant now) {
        jdbc.sql("""
                UPDATE user_progress
                   SET xp = :xp, streak_current = :current, streak_longest = :longest, freeze_tokens = :tokens,
                       updated_at = :now
                 WHERE user_id = :id
                """)
                .param("xp", xp).param("current", streak.current()).param("longest", streak.longest())
                .param("tokens", streak.freezeTokens()).param("now", Timestamp.from(now)).param("id", userId)
                .update();
    }

    public Map<String, Instant> badges(UUID userId) {
        return jdbc.sql("SELECT badge, earned_at FROM user_badges WHERE user_id = :id").param("id", userId)
                .query((rs, n) -> Map.entry(rs.getString("badge"), rs.getTimestamp("earned_at").toInstant()))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** @return true if the badge is new */
    public boolean insertBadge(UUID userId, Badge badge, Instant now) {
        return jdbc.sql("INSERT INTO user_badges (user_id, badge, earned_at) VALUES (:id, :badge, :now) ON CONFLICT DO NOTHING")
                .param("id", userId).param("badge", badge.name()).param("now", Timestamp.from(now)).update() == 1;
    }

    public record DayRow(LocalDate day, int focusMinutes, int sessions, int tasksCompleted) {}

    public List<DayRow> days(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                SELECT day, focus_seconds / 60 AS minutes, sessions, tasks_completed
                  FROM user_daily_stats
                 WHERE user_id = :id AND day BETWEEN :from AND :to
                   AND (focus_seconds > 0 OR tasks_completed > 0)
                 ORDER BY day
                """)
                .param("id", userId).param("from", from).param("to", to)
                .query((rs, n) -> new DayRow(rs.getObject("day", LocalDate.class), rs.getInt("minutes"),
                        rs.getInt("sessions"), rs.getInt("tasks_completed")))
                .list();
    }
}
