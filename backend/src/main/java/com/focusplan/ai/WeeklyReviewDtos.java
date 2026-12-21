package com.focusplan.ai;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class WeeklyReviewDtos {

    private WeeklyReviewDtos() {}

    public enum Status { PENDING, READY, FAILED }

    /** What the model writes, stored as JSON. */
    public record ReviewContent(String headline, String summary, List<String> wins, List<String> patterns,
            List<String> suggestions) {}

    /** The numbers the review is written from; also shown next to it. */
    public record WeekFacts(LocalDate weekStart, LocalDate weekEnd, int focusMinutes, int previousWeekFocusMinutes,
            int sessionsCompleted, int tasksPlanned, int tasksDone, int tasksSkipped, int rolloverDays,
            int busiestDayMinutes, double estimateRatio, int estimateSamples, int currentStreak,
            List<DayMinutes> days, List<GoalMinutes> goals) {

        boolean isEmpty() {
            return focusMinutes == 0 && tasksPlanned == 0;
        }
    }

    public record DayMinutes(LocalDate date, int minutes) {}

    public record GoalMinutes(String goal, int minutes) {}

    public record ReviewView(LocalDate weekStart, Status status, ReviewContent content, Instant updatedAt) {}

    public record GenerateRequest(LocalDate weekStart) {}
}
