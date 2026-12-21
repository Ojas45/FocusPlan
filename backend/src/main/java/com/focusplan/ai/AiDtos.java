package com.focusplan.ai;

import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskPriority;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AiDtos {

    private AiDtos() {}

    /**
     * @param goal    what the user wants to achieve, e.g. a goal's title
     * @param details optional context: what's done already, constraints
     * @param goalId  optional goal the confirmed tasks will belong to
     */
    public record BreakdownRequest(
            @NotBlank @Size(max = 200) String goal,
            @Size(max = 1000) String details,
            @NotNull LocalDate deadline,
            UUID goalId) {}

    /**
     * A proposed task for the user to review. {@code estimatedMinutes} is the AI's estimate; {@code adjustedMinutes}
     * corrects it with the user's own history (equal when there isn't enough history).
     */
    public record ProposedTask(String title, int estimatedMinutes, int adjustedMinutes, TaskPriority priority,
            LocalDate suggestedDate) {}

    public record BreakdownProposal(String goal, LocalDate deadline, UUID goalId, List<ProposedTask> tasks,
            double estimateRatio, int aiRequestsLeftToday) {}

    public record ConfirmedTask(
            @NotBlank @Size(max = 300) String title,
            @Min(1) @Max(1440) Integer estimatedMinutes,
            @NotNull TaskPriority priority,
            @NotNull LocalDate plannedDate) {}

    /** The tasks the user kept, possibly edited. Saved only now. */
    public record ConfirmBreakdownRequest(
            UUID goalId,
            LocalDate deadline,
            @NotEmpty @Size(max = 30) List<@Valid @NotNull ConfirmedTask> tasks) {}

    public record ConfirmBreakdownResponse(List<TaskResponse> tasks) {}

    /** The model's answer, in the field names the prompt asks for. */
    record ModelBreakdown(List<ModelTask> tasks) {}

    record ModelTask(
            String title,
            @com.fasterxml.jackson.annotation.JsonProperty("est_minutes") Integer estMinutes,
            String priority,
            @com.fasterxml.jackson.annotation.JsonProperty("suggested_date") String suggestedDate) {}
}
