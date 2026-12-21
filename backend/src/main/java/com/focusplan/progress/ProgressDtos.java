package com.focusplan.progress;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ProgressDtos {

    private ProgressDtos() {}

    public record ProgressResponse(int xp, int level, int levelStartXp, int nextLevelXp, StreakView streak,
            Totals totals, List<BadgeView> badges) {}

    public record StreakView(int current, int longest, int freezeTokens, int freezesNeeded, boolean todayCounts,
            int thresholdMinutes, int maxFreezeTokens, int earnEveryDays) {}

    public record Totals(int focusMinutes, int sessions, int tasksCompleted, int activeDays) {}

    /** {@code earnedAt} is null while the badge is still locked. */
    public record BadgeView(String id, String title, String description, Instant earnedAt) {}

    public record HeatmapResponse(int year, int totalMinutes, int activeDays, int bestDayMinutes, List<HeatmapDay> days) {}

    public record HeatmapDay(LocalDate date, int focusMinutes, int sessions, int tasksCompleted) {}

    /**
     * One thing that happened. Which fields are set depends on {@code kind}: SESSION_COMPLETED (minutes, taskTitle),
     * TASK_COMPLETED (taskTitle), TASK_MISSED (taskTitle, date), BADGE_EARNED (badgeId, badgeTitle), LEVEL_UP (level).
     * {@code taskTitle} is null if the task has since been deleted.
     */
    public record FeedItem(long id, String kind, Instant occurredAt, String taskTitle, Integer minutes, LocalDate date,
            String badgeId, String badgeTitle, Integer level) {}

    public record FeedResponse(List<FeedItem> items, Long nextBefore) {}
}
