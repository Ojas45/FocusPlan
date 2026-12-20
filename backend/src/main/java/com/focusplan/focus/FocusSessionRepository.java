package com.focusplan.focus;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FocusSessionRepository extends JpaRepository<FocusSession, UUID> {

    Optional<FocusSession> findByIdAndUserId(UUID id, UUID userId);

    Optional<FocusSession> findFirstByUserIdAndStatusIn(UUID userId, Collection<FocusStatus> statuses);

    @Query("""
            select s from FocusSession s
            where s.status in (com.focusplan.focus.FocusStatus.RUNNING, com.focusplan.focus.FocusStatus.PAUSED)
              and s.lastActivityAt < :cutoff""")
    List<FocusSession> findStale(@Param("cutoff") Instant cutoff);
}
