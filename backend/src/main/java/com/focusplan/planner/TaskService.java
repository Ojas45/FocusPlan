package com.focusplan.planner;

import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.events.EventOutbox;
import com.focusplan.events.EventType;
import com.focusplan.planner.PlannerDtos.MoveTaskRequest;
import com.focusplan.planner.PlannerDtos.TaskRequest;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.focusplan.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    private final TaskRepository tasks;
    private final GoalService goalService;
    private final Clock clock;
    private final EventOutbox outbox;
    private final UserService users;

    public TaskService(TaskRepository tasks, GoalService goalService, Clock clock, EventOutbox outbox,
            UserService users) {
        this.tasks = tasks;
        this.goalService = goalService;
        this.clock = clock;
        this.outbox = outbox;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> list(UUID userId, DateRange range) {
        return tasks.findInRange(userId, range.from(), range.to()).stream().map(TaskResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public TaskResponse get(UUID userId, UUID taskId) {
        return TaskResponse.from(owned(userId, taskId));
    }

    @Transactional
    public TaskResponse create(UUID userId, TaskRequest request) {
        goalService.requireOwned(userId, request.goalId());
        Instant now = clock.instant();
        int position = request.position() != null
                ? request.position()
                : tasks.nextPosition(userId, request.plannedDate());
        Task task = new Task(userId, request.title().trim(), request.plannedDate(), position, now);
        task.edit(task.getTitle(), blankToNull(request.notes()), request.goalId(), request.estimatedMinutes(), now);
        task.plan(request.priority() != null ? request.priority() : TaskPriority.MEDIUM, request.deadline(), now);
        return TaskResponse.from(tasks.save(task));
    }

    /** Full update. A different {@code plannedDate} moves the task like {@link #move}. */
    @Transactional
    public TaskResponse update(UUID userId, UUID taskId, TaskRequest request) {
        goalService.requireOwned(userId, request.goalId());
        Task task = owned(userId, taskId);
        Instant now = clock.instant();
        task.edit(request.title().trim(), blankToNull(request.notes()), request.goalId(), request.estimatedMinutes(), now);
        task.plan(request.priority() != null ? request.priority() : task.getPriority(), request.deadline(), now);
        if (!request.plannedDate().equals(task.getPlannedDate())) {
            int position = request.position() != null ? request.position() : tasks.nextPosition(userId, request.plannedDate());
            task.moveTo(request.plannedDate(), position, now);
        } else if (request.position() != null) {
            task.reorder(request.position(), now);
        }
        return TaskResponse.from(task);
    }

    @Transactional
    public TaskResponse move(UUID userId, UUID taskId, MoveTaskRequest request) {
        Task task = owned(userId, taskId);
        int position = request.position() != null ? request.position() : tasks.nextPosition(userId, request.date());
        task.moveTo(request.date(), position, clock.instant());
        return TaskResponse.from(task);
    }

    @Transactional
    public TaskResponse complete(UUID userId, UUID taskId) {
        Task task = owned(userId, taskId);
        boolean wasDone = task.getStatus() == TaskStatus.DONE;
        task.complete(clock.instant());
        if (!wasDone) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("taskId", task.getId());
            payload.put("goalId", task.getGoalId());
            payload.put("priority", task.getPriority().name());
            payload.put("plannedDate", task.getPlannedDate());
            payload.put("day", task.getCompletedAt().atZone(users.zoneOf(userId)).toLocalDate());
            outbox.append(EventType.TASK_COMPLETED, userId, payload);
        }
        return TaskResponse.from(task);
    }

    @Transactional
    public TaskResponse skip(UUID userId, UUID taskId) {
        Task task = owned(userId, taskId);
        task.skip(clock.instant());
        return TaskResponse.from(task);
    }

    @Transactional
    public TaskResponse reopen(UUID userId, UUID taskId) {
        Task task = owned(userId, taskId);
        task.reopen(clock.instant());
        return TaskResponse.from(task);
    }

    @Transactional
    public void delete(UUID userId, UUID taskId) {
        tasks.delete(owned(userId, taskId));
    }

    /** Throws 404 unless the task exists and belongs to the user. */
    public void requireOwned(UUID userId, UUID taskId) {
        if (taskId != null && !tasks.existsByIdAndUserId(taskId, userId)) {
            throw new ResourceNotFoundException("Task not found");
        }
    }

    private Task owned(UUID userId, UUID taskId) {
        return tasks.findByIdAndUserId(taskId, userId).orElseThrow(() -> new ResourceNotFoundException("Task not found"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
