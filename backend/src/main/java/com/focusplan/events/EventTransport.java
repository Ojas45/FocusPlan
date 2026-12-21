package com.focusplan.events;

/** Where the outbox relay sends events. Throws if the event couldn't be handed over; the relay retries it later. */
public interface EventTransport {

    void send(DomainEvent event) throws Exception;
}
