package com.focusplan.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.progress.ProgressDtos.ProgressResponse;
import com.focusplan.progress.XpRules;
import com.focusplan.support.IntegrationTest;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

/** What happens to an event while its broker (or consumer) is failing. */
class OutboxRelayIntegrationTests extends IntegrationTest {

    private record Stored(int attempts, Instant nextAttemptAt, Instant publishedAt, String lastError) {}

    @Autowired EventTransport working;
    @Autowired ObjectMapper mapper;
    @Autowired EventsProperties props;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager txManager;

    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

    /** Fails only for this user, so rows left by other tests don't matter. */
    private OutboxRelay relayFailingFor(TestUser user, Instant now) {
        EventTransport broken = event -> {
            if (event.userId().equals(user.id())) throw new IllegalStateException("broker down ".repeat(50));
            working.send(event);
        };
        return new OutboxRelay(jdbc, broken, mapper, props, Clock.fixed(now, ZoneOffset.UTC), txManager, metrics);
    }

    private OutboxRelay workingRelay(Instant now) {
        return new OutboxRelay(jdbc, working, mapper, props, Clock.fixed(now, ZoneOffset.UTC), txManager, metrics);
    }

    private TestUser userWhoCompletedATask() {
        TestUser user = newUser();
        TaskResponse task = post(user, "/api/v1/tasks",
                Map.of("title", "Read", "plannedDate", LocalDate.now(ZoneOffset.UTC).toString()))
                .expectStatus().isCreated().expectBody(TaskResponse.class).returnResult().getResponseBody();
        post(user, "/api/v1/tasks/" + task.id() + "/complete", null).expectStatus().isOk();
        return user;
    }

    private Stored stored(TestUser user) {
        return jdbc.sql("""
                SELECT attempts, next_attempt_at, published_at, last_error FROM outbox_events
                 WHERE user_id = :id AND type = 'TASK_COMPLETED'""").param("id", user.id()).query(Stored.class).single();
    }

    private int xp(TestUser user) {
        return get(user, "/api/v1/progress").expectStatus().isOk().expectBody(ProgressResponse.class)
                .returnResult().getResponseBody().xp();
    }

    @Test
    void aFailedEventWaitsLongerEachTimeAndIsDeliveredOnceTheBrokerIsBack() {
        TestUser user = userWhoCompletedATask();
        Instant now = Instant.now().plusSeconds(1);

        relayFailingFor(user, now).relayPending();
        Stored first = stored(user);
        assertThat(first.attempts()).isEqualTo(1);
        assertThat(first.publishedAt()).isNull();
        assertThat(first.lastError()).startsWith("IllegalStateException: broker down").hasSizeLessThan(450);
        long firstWait = first.nextAttemptAt().getEpochSecond() - now.getEpochSecond();

        relayFailingFor(user, now).relayPending();
        assertThat(stored(user).attempts()).as("not due yet").isEqualTo(1);

        Instant later = now.plusSeconds(60);
        relayFailingFor(user, later).relayPending();
        assertThat(stored(user).nextAttemptAt().getEpochSecond() - later.getEpochSecond()).isGreaterThan(firstWait);
        assertThat(xp(user)).isZero();

        workingRelay(later.plusSeconds(60)).relayPending();
        assertThat(stored(user).publishedAt()).isNotNull();
        assertThat(stored(user).lastError()).isNull();
        assertThat(xp(user)).isEqualTo(XpRules.TASK);
        assertThat(metrics.counter("focusplan.events.relayed", "type", "TASK_COMPLETED", "result", "failed").count())
                .isEqualTo(2);
    }

    @Test
    void anEventThatKeepsFailingIsParkedInsteadOfBlockingTheRest() {
        TestUser user = userWhoCompletedATask();
        TestUser other = userWhoCompletedATask();
        Instant now = Instant.now().plusSeconds(1);
        for (int i = 0; i < props.maxAttempts(); i++) {
            relayFailingFor(user, now.plusSeconds(i * 600L)).relayPending();
        }
        assertThat(stored(user).attempts()).isEqualTo(props.maxAttempts());
        assertThat(xp(other)).isEqualTo(XpRules.TASK);

        workingRelay(now.plusSeconds(400 * 86400L)).relayPending();
        assertThat(stored(user).publishedAt()).as("parked for a person to look at").isNull();
        jdbc.sql("DELETE FROM outbox_events WHERE user_id = :id").param("id", user.id()).update();
    }
}
