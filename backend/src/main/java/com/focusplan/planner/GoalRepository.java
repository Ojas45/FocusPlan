package com.focusplan.planner;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoalRepository extends JpaRepository<Goal, UUID> {

    Optional<Goal> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByIdAndUserId(UUID id, UUID userId);

    List<Goal> findByUserIdOrderByCreatedAtAsc(UUID userId);

    List<Goal> findByUserIdAndArchivedFalseOrderByCreatedAtAsc(UUID userId);
}
