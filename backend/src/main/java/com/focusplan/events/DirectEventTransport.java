package com.focusplan.events;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * No broker: the relay hands each event to every consumer in this process. Same at-least-once, idempotent
 * semantics as Kafka, for deployments without a Kafka cluster and for tests.
 */
@Component
@ConditionalOnProperty(name = "app.events.transport", havingValue = "direct")
class DirectEventTransport implements EventTransport {

    private final List<EventConsumer> consumers;
    private final IdempotentDelivery delivery;

    DirectEventTransport(List<EventConsumer> consumers, IdempotentDelivery delivery) {
        this.consumers = consumers;
        this.delivery = delivery;
    }

    @Override
    public void send(DomainEvent event) {
        // A failure part-way leaves the event unpublished; consumers that already succeeded skip it next time.
        consumers.forEach(c -> delivery.deliver(c, event));
    }
}
