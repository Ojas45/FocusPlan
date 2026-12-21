package com.focusplan.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.progress.ProgressDtos.FeedResponse;
import com.focusplan.progress.ProgressDtos.ProgressResponse;
import com.focusplan.progress.XpRules;
import com.focusplan.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.ObjectMapper;

/** The same event path through a real broker: outbox -> relay -> Kafka topic -> one consumer group per consumer. */
@TestPropertySource(properties = "app.events.transport=kafka")
@Import(KafkaEventsIntegrationTests.Broker.class)
class KafkaEventsIntegrationTests extends IntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Broker {
        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return new KafkaContainer("apache/kafka-native:4.1.1");
        }
    }

    @Autowired OutboxRelay relay;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired ObjectMapper mapper;
    @Autowired EventsProperties props;

    private ProgressResponse progress(TestUser user) {
        return get(user, "/api/v1/progress").expectStatus().isOk().expectBody(ProgressResponse.class)
                .returnResult().getResponseBody();
    }

    private int feedSize(TestUser user) {
        return get(user, "/api/v1/progress/feed").expectStatus().isOk().expectBody(FeedResponse.class)
                .returnResult().getResponseBody().items().size();
    }

    @Test
    void eventsTravelThroughKafkaToEveryConsumerExactlyOnce() throws Exception {
        TestUser user = newUser();
        TaskResponse task = post(user, "/api/v1/tasks",
                Map.of("title", "Through the broker", "plannedDate", LocalDate.now(ZoneOffset.UTC).toString()))
                .expectStatus().isCreated().expectBody(TaskResponse.class).returnResult().getResponseBody();
        post(user, "/api/v1/tasks/" + task.id() + "/complete", null).expectStatus().isOk();

        assertThat(relay.relayPending()).isPositive();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            relay.relayPending(); // follow-up events (the badge) go through the broker too
            assertThat(progress(user).xp()).isEqualTo(XpRules.TASK);
            assertThat(feedSize(user)).isEqualTo(2); // the task, and the "first tick" badge
        });

        // Kafka delivers at least once: send the same event again, as a producer retry would.
        DomainEvent again = new DomainEvent(java.util.UUID.nameUUIDFromBytes("x".getBytes()), EventType.TASK_COMPLETED,
                user.id(), Instant.now(), mapper.readTree(mapper.writeValueAsString(Map.of(
                        "taskId", task.id(), "priority", "MEDIUM", "day", LocalDate.now(ZoneOffset.UTC).toString()))));
        for (int i = 0; i < 2; i++) {
            kafka.send(props.topic(), user.id().toString(), mapper.writeValueAsString(again)).get();
        }
        // The duplicate event id is handled once by the feed, and the XP for that task was already paid.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(feedSize(user)).isEqualTo(3));
        Thread.sleep(1_000);
        assertThat(feedSize(user)).isEqualTo(3);
        assertThat(progress(user).xp()).isEqualTo(XpRules.TASK);
    }
}
