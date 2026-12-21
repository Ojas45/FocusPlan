package com.focusplan.events;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/** Topics and error handling for the Kafka transport. Nothing here exists with {@code app.events.transport=direct}. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.events.transport", havingValue = "kafka", matchIfMissing = true)
class KafkaEventsConfig {

    @Bean
    NewTopic eventsTopic(EventsProperties props) {
        return TopicBuilder.name(props.topic()).partitions(props.partitions()).replicas(props.replicas()).build();
    }

    @Bean
    NewTopic eventsDeadLetterTopic(EventsProperties props) {
        return TopicBuilder.name(props.deadLetterTopic()).partitions(1).replicas(props.replicas()).build();
    }

    /**
     * A consumer that keeps failing on a record retries it with backoff (about 15 s in all), then the record goes to
     * the dead-letter topic so the partition isn't blocked. Idempotency makes the retries safe.
     */
    @Bean
    CommonErrorHandler eventsErrorHandler(KafkaTemplate<String, String> kafka, EventsProperties props) {
        DeadLetterPublishingRecoverer toDeadLetters = new DeadLetterPublishingRecoverer(kafka,
                (record, e) -> new TopicPartition(props.deadLetterTopic(), 0));
        ExponentialBackOff backOff = new ExponentialBackOff(500, 2.0);
        backOff.setMaxElapsedTime(15_000);
        return new DefaultErrorHandler(toDeadLetters, backOff);
    }
}
