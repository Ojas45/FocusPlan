package com.focusplan.events;

import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * One listener container per {@link EventConsumer}, each in its own consumer group ({@code focusplan-<name>}), so
 * every consumer sees every event and keeps its own offsets. Several app instances share each group's partitions.
 */
@Component
@ConditionalOnProperty(name = "app.events.transport", havingValue = "kafka", matchIfMissing = true)
class KafkaEventListeners implements SmartLifecycle {

    private final List<ConcurrentMessageListenerContainer<String, String>> containers = new ArrayList<>();
    private volatile boolean running;

    KafkaEventListeners(List<EventConsumer> consumers, ConcurrentKafkaListenerContainerFactory<String, String> factory,
            IdempotentDelivery delivery, ObjectMapper mapper, EventsProperties props) {
        for (EventConsumer consumer : consumers) {
            ConcurrentMessageListenerContainer<String, String> container = factory.createContainer(props.topic());
            container.getContainerProperties().setGroupId("focusplan-" + consumer.name());
            container.getContainerProperties().setMessageListener((MessageListener<String, String>) (
                    ConsumerRecord<String, String> record) ->
                    delivery.deliver(consumer, mapper.readValue(record.value(), DomainEvent.class)));
            container.setBeanName("events-" + consumer.name());
            containers.add(container);
        }
    }

    @Override
    public void start() {
        containers.forEach(ConcurrentMessageListenerContainer::start);
        running = true;
    }

    @Override
    public void stop() {
        containers.forEach(ConcurrentMessageListenerContainer::stop);
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
