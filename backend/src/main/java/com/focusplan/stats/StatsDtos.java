package com.focusplan.stats;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class StatsDtos {

    private StatsDtos() {}

    /**
     * @param plannedMinutes   sum of estimates on today's tasks that weren't skipped
     * @param scheduledMinutes time blocked out on today's calendar
     * @param focusMinutes     focus actually done today, including a session still in progress
     */
    public record TodayStats(
            LocalDate date,
            int plannedMinutes,
            int scheduledMinutes,
            int focusMinutes,
            int sessionsCompleted,
            int tasksDone,
            int tasksTotal) {}

    public record DayFocus(LocalDate date, int focusMinutes) {}

    /** {@code goalId} is null for focus on tasks without a goal, or sessions without a task. */
    public record GoalFocus(UUID goalId, String title, String color, int focusMinutes) {}

    public record WeekStats(LocalDate start, LocalDate end, int totalMinutes, List<DayFocus> days, List<GoalFocus> goals) {}

    /** A day counts toward a streak once it has at least {@code thresholdMinutes} of completed focus. */
    public record StreakStats(int current, int longest, int thresholdMinutes, boolean todayCounts, int freezeTokens) {}
}
