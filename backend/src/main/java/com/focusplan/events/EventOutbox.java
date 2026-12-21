package com.focusplan.events;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Records a domain event in the transactional outbox. Must be called inside the transaction that makes the change,
 * so the event exists if and only if the change committed. The relay delivers it afterwards.
 */
@Component
public class EventOutbox {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;
    private final Clock clock;

    public EventOutbox(JdbcClient jdbc, ObjectMapper mapper, Clock clock) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** Appends an event with a fresh id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID append(EventType type, UUID userId, Map<String, ?> payload) {
        return append(UUID.randomUUID(), type, userId, payload);
    }

    /**
     * Appends an event with a given id. Using an id derived from what happened (e.g. "badge X for user Y") makes
     * the append itself idempotent: a second append with the same id is ignored.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID append(UUID eventId, EventType type, UUID userId, Map<String, ?> payload) {
        jdbc.sql("""
                INSERT INTO outbox_events (event_id, type, user_id, payload, occurred_at, next_attempt_at)
                VALUES (:eventId, :type, :userId, CAST(:payload AS jsonb), :now, :now)
                ON CONFLICT (event_id) DO NOTHING
                """)
                .param("eventId", eventId)
                .param("type", type.name())
                .param("userId", userId)
                .param("payload", mapper.writeValueAsString(payload))
                .param("now", Timestamp.from(clock.instant()))
                .update();
        return eventId;
    }

    /** A stable id for an event that must happen at most once, built from its parts. */
    public static UUID idFor(Object... parts) {
        return UUID.nameUUIDFromBytes(String.join(":", java.util.Arrays.stream(parts).map(String::valueOf).toList())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
