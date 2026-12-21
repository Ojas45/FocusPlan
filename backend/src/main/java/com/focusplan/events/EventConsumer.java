package com.focusplan.events;

/**
 * Something that reacts to domain events. {@link #handle} runs in a transaction together with the record that
 * this consumer has seen the event, so it runs at most once per event id even when delivery repeats.
 */
public interface EventConsumer {

    /** Stable name, used as the idempotency scope and (with Kafka) in the consumer group id. */
    String name();

    void handle(DomainEvent event);
}
