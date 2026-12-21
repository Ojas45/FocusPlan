package com.focusplan.events;

import java.sql.Timestamp;
import java.time.Clock;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Hands an event to a consumer exactly once per (consumer, event id): the consumer's changes and the
 * {@code processed_events} row commit together, so a redelivered event finds the row and is skipped, and a
 * failure rolls both back so the event can be tried again.
 */
@Component
public class IdempotentDelivery {

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    public IdempotentDelivery(JdbcClient jdbc, PlatformTransactionManager txManager, Clock clock) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** @return true if the consumer handled the event now, false if it had already */
    public boolean deliver(EventConsumer consumer, DomainEvent event) {
        Boolean handled = tx.execute(status -> {
            int claimed = jdbc.sql("""
                    INSERT INTO processed_events (consumer, event_id, processed_at) VALUES (:consumer, :eventId, :now)
                    ON CONFLICT DO NOTHING
                    """)
                    .param("consumer", consumer.name())
                    .param("eventId", event.eventId())
                    .param("now", Timestamp.from(clock.instant()))
                    .update();
            if (claimed == 0) {
                return false;
            }
            consumer.handle(event);
            return true;
        });
        return Boolean.TRUE.equals(handled);
    }
}
