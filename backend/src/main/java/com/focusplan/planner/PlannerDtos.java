package com.focusplan.planner;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Request and response bodies for the planner endpoints. */
public final class PlannerDtos {

    private PlannerDtos() {}

    /** Goal colours are a fixed palette so they always work in light and dark themes. */
    public static final String GOAL_COLORS = "sage|petrol|mist|ochre|rose|slate";

    public record GoalRequest(
            @NotBlank @Size(max = 200) String title,
            @NotNull @Pattern(regexp = GOAL_COLORS, message = "must be one of: sage, petrol, mist, ochre, rose, slate")
            String color,
            Boolean archived) {}

    public record GoalResponse(UUID id, String title, String color, boolean archived, Instant createdAt) {
        static GoalResponse from(Goal g) {
            return new GoalResponse(g.getId(), g.getTitle(), g.getColor(), g.isArchived(), g.getCreatedAt());
        }
    }

    public record TaskRequest(
            @NotBlank @Size(max = 300) String title,
            @Size(max = 5000) String notes,
            @NotNull LocalDate plannedDate,
            @Min(1) @Max(1440) Integer estimatedMinutes,
            UUID goalId,
            @Min(0) Integer position,
            /** Null keeps the current priority (MEDIUM for a new task). */
            TaskPriority priority,
            LocalDate deadline) {

        /** The fields every client sent before priorities and deadlines existed. */
        public TaskRequest(String title, String notes, LocalDate plannedDate, Integer estimatedMinutes, UUID goalId,
                Integer position) {
            this(title, notes, plannedDate, estimatedMinutes, goalId, position, null, null);
        }
    }

    public record MoveTaskRequest(@NotNull LocalDate date, @Min(0) Integer position) {}

    public record TaskResponse(
            UUID id,
            String title,
            String notes,
            LocalDate plannedDate,
            Integer estimatedMinutes,
            UUID goalId,
            TaskStatus status,
            TaskPriority priority,
            LocalDate deadline,
            int position,
            int rolledOverCount,
            Instant completedAt,
            Instant createdAt) {
        static TaskResponse from(Task t) {
            return new TaskResponse(t.getId(), t.getTitle(), t.getNotes(), t.getPlannedDate(), t.getEstimatedMinutes(),
                    t.getGoalId(), t.getStatus(), t.getPriority(), t.getDeadline(), t.getPosition(), t.getRolledOverCount(), t.getCompletedAt(),
                    t.getCreatedAt());
        }
    }

    public record TimeBlockRequest(
            @NotBlank @Size(max = 200) String title,
            @NotNull Instant startAt,
            @NotNull Instant endAt,
            UUID taskId,
            /** Null means PLAN. */
            BlockKind kind) {

        public TimeBlockRequest(String title, Instant startAt, Instant endAt, UUID taskId) {
            this(title, startAt, endAt, taskId, null);
        }
    }

    public record TimeBlockResponse(UUID id, String title, Instant startAt, Instant endAt, UUID taskId, BlockKind kind,
            boolean auto, UUID calendarId) {
        public static TimeBlockResponse from(TimeBlock b) {
            return new TimeBlockResponse(b.getId(), b.getTitle(), b.getStartAt(), b.getEndAt(), b.getTaskId(), b.getKind(),
                    b.isAuto(), b.getCalendarId());
        }
    }
}
