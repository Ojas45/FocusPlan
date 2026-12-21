package com.focusplan.planner;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    Optional<Task> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select t from Task t
            where t.userId = :userId and t.plannedDate between :from and :to
            order by t.plannedDate, t.position, t.createdAt""")
    List<Task> findInRange(@Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Unfinished tasks dated up to {@code last}, overdue ones included. */
    @Query("""
            select t from Task t
            where t.userId = :userId and t.status = com.focusplan.planner.TaskStatus.TODO and t.plannedDate <= :last
            order by t.plannedDate, t.position, t.createdAt""")
    List<Task> findTodoUpTo(@Param("userId") UUID userId, @Param("last") LocalDate last);

    @Query("select coalesce(max(t.position), -1) + 1 from Task t where t.userId = :userId and t.plannedDate = :date")
    int nextPosition(@Param("userId") UUID userId, @Param("date") LocalDate date);

    /**
     * Moves every unfinished task dated before {@code today} to {@code today}, for users in one time zone, and records a
     * TASK_MISSED event for each in the outbox, in the same statement. {@code rolled_over_count} goes up by the number of
     * days skipped, so a missed run still counts correctly. The event id is derived from the task and the day it missed,
     * so running this twice (or on two instances) never records the same miss twice.
     *
     * @return tasks moved
     */
    @Modifying
    @Query(value = """
            WITH moved AS (
                UPDATE tasks t
                   SET rolled_over_count = t.rolled_over_count + (CAST(:today AS date) - t.planned_date),
                       planned_date      = CAST(:today AS date),
                       updated_at        = :now
                  FROM users u, tasks before
                 WHERE u.id = t.user_id
                   AND before.id = t.id
                   AND u.timezone = :timezone
                   AND t.status = 'TODO'
                   AND t.planned_date < CAST(:today AS date)
             RETURNING t.id, t.user_id, before.planned_date AS missed_date
            )
            INSERT INTO outbox_events (event_id, type, user_id, payload, occurred_at, next_attempt_at)
            SELECT md5('missed:' || id || ':' || missed_date)::uuid, 'TASK_MISSED', user_id,
                   jsonb_build_object('taskId', id, 'plannedDate', missed_date, 'movedTo', CAST(:today AS date)),
                   :now, :now
              FROM moved
            ON CONFLICT (event_id) DO NOTHING""", nativeQuery = true)
    int rollOver(@Param("timezone") String timezone, @Param("today") LocalDate today, @Param("now") Instant now);
}
