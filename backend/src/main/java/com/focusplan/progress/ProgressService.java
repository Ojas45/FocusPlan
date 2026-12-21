package com.focusplan.progress;

import com.focusplan.common.error.BadRequestException;
import com.focusplan.progress.ProgressDtos.BadgeView;
import com.focusplan.progress.ProgressDtos.FeedItem;
import com.focusplan.progress.ProgressDtos.FeedResponse;
import com.focusplan.progress.ProgressDtos.HeatmapDay;
import com.focusplan.progress.ProgressDtos.HeatmapResponse;
import com.focusplan.progress.ProgressDtos.ProgressResponse;
import com.focusplan.progress.ProgressDtos.StreakView;
import com.focusplan.progress.ProgressDtos.Totals;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the progress read models. They are kept up to date by the event consumers, usually within a second. */
@Service
public class ProgressService {

    private static final int FEED_MAX = 50;

    private final ProgressRepository repo;
    private final JdbcClient jdbc;
    private final UserService users;
    private final Clock clock;

    public ProgressService(ProgressRepository repo, JdbcClient jdbc, UserService users, Clock clock) {
        this.repo = repo;
        this.jdbc = jdbc;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ProgressResponse progress(UUID userId) {
        LocalDate today = clock.instant().atZone(users.zoneOf(userId)).toLocalDate();
        int xp = repo.totalXp(userId);
        int level = Levels.levelFor(xp);
        // Computed now, not read from the snapshot, so "today" is today even if no event has arrived yet.
        StreakCalculator.Streak s = StreakCalculator.compute(repo.qualifyingDays(userId), today);
        ProgressRepository.Totals t = repo.totals(userId);
        Map<String, Instant> owned = repo.badges(userId);
        List<BadgeView> badges = Arrays.stream(Badge.values())
                .map(b -> new BadgeView(b.name(), b.title(), b.description(), owned.get(b.name())))
                .toList();
        return new ProgressResponse(xp, level, Levels.xpForLevel(level), Levels.xpForLevel(level + 1),
                new StreakView(s.current(), s.longest(), s.freezeTokens(), s.freezesNeeded(), s.todayCounts(),
                        StreakCalculator.THRESHOLD_MINUTES, StreakCalculator.MAX_TOKENS, StreakCalculator.EARN_EVERY_DAYS),
                new Totals(t.focusMinutes(), t.sessions(), t.tasksCompleted(), t.activeDays()),
                badges);
    }

    /** Defaults to the current year in the user's time zone. */
    @Transactional(readOnly = true)
    public HeatmapResponse heatmap(UUID userId, Integer year) {
        int y = year != null ? year : clock.instant().atZone(users.zoneOf(userId)).getYear();
        if (y < 2000 || y > 2100) {
            throw new BadRequestException("'year' is out of range");
        }
        List<HeatmapDay> days = repo.days(userId, LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31)).stream()
                .map(d -> new HeatmapDay(d.day(), d.focusMinutes(), d.sessions(), d.tasksCompleted()))
                .toList();
        int total = days.stream().mapToInt(HeatmapDay::focusMinutes).sum();
        int active = (int) days.stream().filter(d -> d.focusMinutes() > 0).count();
        int best = days.stream().mapToInt(HeatmapDay::focusMinutes).max().orElse(0);
        return new HeatmapResponse(y, total, active, best, days);
    }

    /** Newest first. Pass the previous page's {@code nextBefore} as {@code before} for the next page. */
    @Transactional(readOnly = true)
    public FeedResponse feed(UUID userId, Long before, Integer limit) {
        int size = limit == null ? 20 : Math.max(1, Math.min(limit, FEED_MAX));
        List<FeedItem> items = jdbc.sql("""
                SELECT f.id, f.kind, f.occurred_at, f.payload ->> 'badge' AS badge,
                       (f.payload ->> 'level')::int                        AS level,
                       (f.payload ->> 'focusedSeconds')::int / 60          AS minutes,
                       COALESCE(f.payload ->> 'plannedDate', f.payload ->> 'day') AS date,
                       t.title                                             AS task_title
                  FROM activity_feed f
                  LEFT JOIN tasks t ON t.id = (f.payload ->> 'taskId')::uuid AND t.user_id = f.user_id
                 WHERE f.user_id = :userId AND (CAST(:before AS bigint) IS NULL OR f.id < :before)
                 ORDER BY f.id DESC
                 LIMIT :limit
                """)
                .param("userId", userId)
                .param("before", before)
                .param("limit", size + 1)
                .query((rs, n) -> {
                    String badgeId = rs.getString("badge");
                    String badgeTitle = badgeId == null ? null : badgeTitle(badgeId);
                    String date = rs.getString("date");
                    return new FeedItem(rs.getLong("id"), rs.getString("kind"),
                            rs.getTimestamp("occurred_at").toInstant(), rs.getString("task_title"),
                            (Integer) rs.getObject("minutes"), date == null ? null : LocalDate.parse(date), badgeId,
                            badgeTitle, (Integer) rs.getObject("level"));
                })
                .list();
        boolean more = items.size() > size;
        List<FeedItem> page = more ? items.subList(0, size) : items;
        return new FeedResponse(page, more ? page.getLast().id() : null);
    }

    private static String badgeTitle(String id) {
        try {
            return Badge.valueOf(id).title();
        } catch (IllegalArgumentException e) {
            return id;
        }
    }
}
