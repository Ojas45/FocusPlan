package com.focusplan.planner;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TimeBlockRepository extends JpaRepository<TimeBlock, UUID> {

    Optional<TimeBlock> findByIdAndUserId(UUID id, UUID userId);

    /** Blocks that overlap [from, to). */
    @Query("""
            select b from TimeBlock b
            where b.userId = :userId and b.startAt < :to and b.endAt > :from
            order by b.startAt""")
    List<TimeBlock> findOverlapping(@Param("userId") UUID userId, @Param("from") Instant from, @Param("to") Instant to);
}
