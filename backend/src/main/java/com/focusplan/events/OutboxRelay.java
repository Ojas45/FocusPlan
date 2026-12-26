package com.focusplan.events;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Moves events from the outbox to the transport. Each batch claims rows with {@code FOR UPDATE SKIP LOCKED}, so several
 * instances can relay at once without sending a row twice at the same time. A row that fails is retried with
 * backoff; after {@code maxAttempts} it is parked (left unpublished, retried no more) and logged.
 * Delivery is at least once: a crash between sending and marking resends, and consumers are idempotent.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Instant PARKED = Instant.parse("9999-01-01T00:00:00Z");

    private final JdbcClient jdbc;
    private final EventTransport transport;
    private final ObjectMapper mapper;
    private final EventsProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final MeterRegistry metrics;

    public OutboxRelay(JdbcClient jdbc, EventTransport transport, ObjectMapper mapper, EventsProperties props, Clock clock,
            PlatformTransactionManager txManager, MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.transport = transport;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
        this.metrics = metrics;
        this.tx = new TransactionTemplate(txManager);
    }

    @Scheduled(cron = "${app.events.relay-cron:* * * * * *}", zone = "UTC")
    public void scheduledRelay() {
        relayPending();
    }

    /**
     * Relays until nothing is due (consumers may add events, e.g. a badge, while it runs).
     * @return events published
     */
    public int relayPending() {
        int total = 0;
        for (int round = 0; round < 20; round++) {
            Integer sent = tx.execute(status -> relayBatch());
            if (sent == null || sent == 0) {
                break;
            }
            total += sent;
        }
        return total;
    }

    private int relayBatch() {
        Instant now = clock.instant();
        List<Row> rows = jdbc.sql("""
                SELECT id, event_id, type, user_id, payload::text AS payload, occurred_at, attempts
                  FROM outbox_events
                 WHERE published_at IS NULL AND next_attempt_at <= :now
                 ORDER BY id
                 LIMIT :limit
                   FOR UPDATE SKIP LOCKED
                """)
                .param("now", Timestamp.from(now))
                .param("limit", props.batchSize())
                .query((rs, n) -> new Row(rs.getLong("id"), rs.getObject("event_id", UUID.class),
                        EventType.valueOf(rs.getString("type")), rs.getObject("user_id", UUID.class),
                        rs.getString("payload"), rs.getTimestamp("occurred_at").toInstant(), rs.getInt("attempts")))
                .list();
        int sent = 0;
        for (Row row : rows) {
            try {
                transport.send(new DomainEvent(row.eventId(), row.type(), row.userId(), row.occurredAt(),
                        mapper.readTree(row.payload())));
                jdbc.sql("UPDATE outbox_events SET published_at = :now, attempts = attempts + 1, last_error = NULL WHERE id = :id")
                        .param("now", Timestamp.from(now)).param("id", row.id()).update();
                count(row, "sent");
                sent++;
            } catch (Exception e) {
                count(row, "failed");
                failed(row, e, now);
            }
        }
        return sent;
    }

    private void count(Row row, String result) {
        metrics.counter("focusplan.events.relayed", "type", row.type().name(), "result", result).increment();
    }

    private void failed(Row row, Exception e, Instant now) {
        int attempts = row.attempts() + 1;
        boolean park = attempts >= props.maxAttempts();
        Instant next = park ? PARKED : now.plus(Duration.ofSeconds(Math.min(300, 1L << Math.min(attempts, 8))));
        String message = String.valueOf(e.getMessage());
        jdbc.sql("UPDATE outbox_events SET attempts = :attempts, next_attempt_at = :next, last_error = :error WHERE id = :id")
                .param("attempts", attempts)
                .param("next", Timestamp.from(next))
                .param("error", e.getClass().getSimpleName() + ": " + message.substring(0, Math.min(400, message.length())))
                .param("id", row.id())
                .update();
        if (park) {
            log.error("Parked outbox event {} ({}) after {} attempts", row.eventId(), row.type(), attempts, e);
        } else {
            log.warn("Couldn't relay outbox event {} ({}), attempt {}: {}", row.eventId(), row.type(), attempts, message);
        }
    }

    private record Row(long id, UUID eventId, EventType type, UUID userId, String payload, Instant occurredAt,
            int attempts) {}
}
