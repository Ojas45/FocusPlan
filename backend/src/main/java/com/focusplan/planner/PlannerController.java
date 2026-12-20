package com.focusplan.planner;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.planner.PlannerDtos.GoalRequest;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.MoveTaskRequest;
import com.focusplan.planner.PlannerDtos.TaskRequest;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.PlannerDtos.TimeBlockRequest;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class PlannerController {

    private final GoalService goals;
    private final TaskService tasks;
    private final TimeBlockService blocks;

    public PlannerController(GoalService goals, TaskService tasks, TimeBlockService blocks) {
        this.goals = goals;
        this.tasks = tasks;
        this.blocks = blocks;
    }

    // Goals

    @GetMapping("/goals")
    public List<GoalResponse> listGoals(@CurrentUserId UUID userId,
                                        @RequestParam(defaultValue = "false") boolean includeArchived) {
        return goals.list(userId, includeArchived);
    }

    @PostMapping("/goals")
    @ResponseStatus(HttpStatus.CREATED)
    public GoalResponse createGoal(@CurrentUserId UUID userId, @Valid @RequestBody GoalRequest request) {
        return goals.create(userId, request);
    }

    @GetMapping("/goals/{id}")
    public GoalResponse getGoal(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return goals.get(userId, id);
    }

    @PutMapping("/goals/{id}")
    public GoalResponse updateGoal(@CurrentUserId UUID userId, @PathVariable UUID id,
                                   @Valid @RequestBody GoalRequest request) {
        return goals.update(userId, id, request);
    }

    @DeleteMapping("/goals/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGoal(@CurrentUserId UUID userId, @PathVariable UUID id) {
        goals.delete(userId, id);
    }

    // Tasks

    /** Tasks planned between {@code from} and {@code to}, inclusive (at most 62 days). */
    @GetMapping("/tasks")
    public List<TaskResponse> listTasks(@CurrentUserId UUID userId,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return tasks.list(userId, DateRange.of(from, to));
    }

    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse createTask(@CurrentUserId UUID userId, @Valid @RequestBody TaskRequest request) {
        return tasks.create(userId, request);
    }

    @GetMapping("/tasks/{id}")
    public TaskResponse getTask(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return tasks.get(userId, id);
    }

    @PutMapping("/tasks/{id}")
    public TaskResponse updateTask(@CurrentUserId UUID userId, @PathVariable UUID id,
                                   @Valid @RequestBody TaskRequest request) {
        return tasks.update(userId, id, request);
    }

    @PostMapping("/tasks/{id}/move")
    public TaskResponse moveTask(@CurrentUserId UUID userId, @PathVariable UUID id,
                                 @Valid @RequestBody MoveTaskRequest request) {
        return tasks.move(userId, id, request);
    }

    @PostMapping("/tasks/{id}/complete")
    public TaskResponse completeTask(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return tasks.complete(userId, id);
    }

    @PostMapping("/tasks/{id}/skip")
    public TaskResponse skipTask(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return tasks.skip(userId, id);
    }

    @PostMapping("/tasks/{id}/reopen")
    public TaskResponse reopenTask(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return tasks.reopen(userId, id);
    }

    @DeleteMapping("/tasks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTask(@CurrentUserId UUID userId, @PathVariable UUID id) {
        tasks.delete(userId, id);
    }

    // Time blocks

    @GetMapping("/time-blocks")
    public List<TimeBlockResponse> listBlocks(@CurrentUserId UUID userId,
                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return blocks.list(userId, DateRange.of(from, to));
    }

    @PostMapping("/time-blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public TimeBlockResponse createBlock(@CurrentUserId UUID userId, @Valid @RequestBody TimeBlockRequest request) {
        return blocks.create(userId, request);
    }

    @PutMapping("/time-blocks/{id}")
    public TimeBlockResponse updateBlock(@CurrentUserId UUID userId, @PathVariable UUID id,
                                         @Valid @RequestBody TimeBlockRequest request) {
        return blocks.update(userId, id, request);
    }

    @DeleteMapping("/time-blocks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBlock(@CurrentUserId UUID userId, @PathVariable UUID id) {
        blocks.delete(userId, id);
    }
}
