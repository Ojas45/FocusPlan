package com.focusplan.planner;

import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.planner.PlannerDtos.GoalRequest;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoalService {

    private final GoalRepository goals;
    private final Clock clock;

    public GoalService(GoalRepository goals, Clock clock) {
        this.goals = goals;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<GoalResponse> list(UUID userId, boolean includeArchived) {
        List<Goal> found = includeArchived
                ? goals.findByUserIdOrderByCreatedAtAsc(userId)
                : goals.findByUserIdAndArchivedFalseOrderByCreatedAtAsc(userId);
        return found.stream().map(GoalResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public GoalResponse get(UUID userId, UUID goalId) {
        return GoalResponse.from(owned(userId, goalId));
    }

    @Transactional
    public GoalResponse create(UUID userId, GoalRequest request) {
        Goal goal = new Goal(userId, request.title().trim(), request.color(), clock.instant());
        if (Boolean.TRUE.equals(request.archived())) {
            goal.update(goal.getTitle(), goal.getColor(), true, clock.instant());
        }
        return GoalResponse.from(goals.save(goal));
    }

    @Transactional
    public GoalResponse update(UUID userId, UUID goalId, GoalRequest request) {
        Goal goal = owned(userId, goalId);
        goal.update(request.title().trim(), request.color(), Boolean.TRUE.equals(request.archived()), clock.instant());
        return GoalResponse.from(goal);
    }

    /** Tasks linked to the goal keep existing; they just lose the link. */
    @Transactional
    public void delete(UUID userId, UUID goalId) {
        goals.delete(owned(userId, goalId));
    }

    /** Throws 404 unless the goal exists and belongs to the user (never reveals other users' ids). */
    public void requireOwned(UUID userId, UUID goalId) {
        if (goalId != null && !goals.existsByIdAndUserId(goalId, userId)) {
            throw new ResourceNotFoundException("Goal not found");
        }
    }

    private Goal owned(UUID userId, UUID goalId) {
        return goals.findByIdAndUserId(goalId, userId).orElseThrow(() -> new ResourceNotFoundException("Goal not found"));
    }
}
