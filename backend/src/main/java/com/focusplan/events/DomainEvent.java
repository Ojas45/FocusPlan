package com.focusplan.events;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The envelope every event travels in, on Kafka and in the outbox. {@code eventId} is the idempotency key:
 * a consumer handles each id at most once. Payloads carry ids, numbers and dates, never task titles or notes.
 */
public record DomainEvent(UUID eventId, EventType type, UUID userId, Instant occurredAt, JsonNode payload) {}
