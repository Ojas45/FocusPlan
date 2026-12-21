package com.focusplan.ai;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Writes weekly reviews on Sunday evenings. Runs hourly (in UTC) and, for every time zone where it is now Sunday from
 * {@value #FROM_HOUR}:00 on, reviews the week for users who opted in and don't have that week's review yet. Missed
 * hours catch up at the next run that same Sunday.
 */
@Component
public class WeeklyReviewJob {

    static final int FROM_HOUR = 18;

    private final WeeklyReviewService reviews;
    private final StructuredAi ai;
    private final JdbcClient jdbc;
    private final Clock clock;

    public WeeklyReviewJob(WeeklyReviewService reviews, StructuredAi ai, JdbcClient jdbc, Clock clock) {
        this.reviews = reviews;
        this.ai = ai;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.ai.weekly-review-cron:0 5 * * * *}", zone = "UTC")
    public int run() {
        if (!ai.isAvailable()) return 0;
        int written = 0;
        List<String> zones = jdbc.sql("""
                SELECT DISTINCT u.timezone FROM users u JOIN planner_settings p ON p.user_id = u.id
                 WHERE p.weekly_review""").query(String.class).list();
        for (String tz : zones) {
            ZonedDateTime local = clock.instant().atZone(ZoneId.of(tz));
            if (local.getDayOfWeek() != DayOfWeek.SUNDAY || local.getHour() < FROM_HOUR) continue;
            LocalDate week = local.toLocalDate().minusDays(6);
            for (UUID userId : due(tz, week)) {
                if (reviews.generateScheduled(userId, week)) written++;
            }
        }
        return written;
    }

    private List<UUID> due(String tz, LocalDate week) {
        return jdbc.sql("""
                SELECT u.id FROM users u JOIN planner_settings p ON p.user_id = u.id
                 WHERE p.weekly_review AND u.timezone = :tz
                   AND NOT EXISTS (SELECT 1 FROM weekly_reviews r WHERE r.user_id = u.id AND r.week_start = :week)
                   AND u.created_at < :weekEnd""")
                .param("tz", tz).param("week", week)
                .param("weekEnd", Timestamp.from(week.plusDays(7).atStartOfDay(ZoneId.of(tz)).toInstant()))
                .query(UUID.class)
                .list();
    }
}
