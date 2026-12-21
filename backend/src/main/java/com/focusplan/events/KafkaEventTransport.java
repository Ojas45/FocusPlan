package com.focusplan.events;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes each event to the events topic, keyed by user id so one user's events stay in one partition, in order.
 * Waits for the broker's acknowledgement before the relay marks the outbox row published.
 */
@Component
@ConditionalOnProperty(name = "app.events.transport", havingValue = "kafka", matchIfMissing = true)
class KafkaEventTransport implements EventTransport {

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final EventsProperties props;

    KafkaEventTransport(KafkaTemplate<String, String> kafka, ObjectMapper mapper, EventsProperties props) {
        this.kafka = kafka;
        this.mapper = mapper;
        this.props = props;
    }

    @Override
    public void send(DomainEvent event) throws Exception {
        kafka.send(props.topic(), event.userId().toString(), mapper.writeValueAsString(event)).get(10, TimeUnit.SECONDS);
    }
}
