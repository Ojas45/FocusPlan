package com.focusplan.events;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param transport   {@code kafka}: the relay publishes to {@code topic} and consumers read it with Kafka listeners.
 *                    {@code direct}: the relay hands each event straight to the consumers, in process (no broker).
 * @param topic       the topic for all domain events, keyed by user id
 * @param partitions  partitions when the app creates the topic
 * @param replicas    replication factor when the app creates the topic
 * @param batchSize   outbox rows the relay claims at a time
 * @param maxAttempts delivery attempts before an outbox row is parked for a person to look at
 * @param keepPublished how long relayed outbox rows are kept
 * @param keepProcessed how long consumers remember an event id (longer than any redelivery window)
 */
@ConfigurationProperties(prefix = "app.events")
public record EventsProperties(Transport transport, String topic, Integer partitions, Integer replicas,
        Integer batchSize, Integer maxAttempts, Duration keepPublished, Duration keepProcessed) {

    public enum Transport { KAFKA, DIRECT }

    public EventsProperties {
        transport = transport == null ? Transport.KAFKA : transport;
        topic = topic == null || topic.isBlank() ? "focusplan.events" : topic;
        partitions = partitions == null ? 3 : partitions;
        replicas = replicas == null ? 1 : replicas;
        batchSize = batchSize == null ? 100 : batchSize;
        maxAttempts = maxAttempts == null ? 10 : maxAttempts;
        keepPublished = keepPublished == null ? Duration.ofDays(7) : keepPublished;
        keepProcessed = keepProcessed == null ? Duration.ofDays(30) : keepProcessed;
    }

    public String deadLetterTopic() {
        return topic + ".DLT";
    }
}
