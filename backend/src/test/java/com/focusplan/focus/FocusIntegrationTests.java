package com.focusplan.focus;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.focus.FocusDtos.SessionResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.support.IntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class FocusIntegrationTests extends IntegrationTest {

    @Autowired FocusSessionRepository sessions;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;
    @Autowired org.springframework.context.ApplicationEventPublisher events;

    private SessionResponse body(org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec spec) {
        return spec.expectBody(SessionResponse.class).returnResult().getResponseBody();
    }

    @Test
    void startPauseResumeEnd() {
        TestUser ada = newUser();
        TaskResponse task = post(ada, "/api/v1/tasks", Map.of("title", "Deep work", "plannedDate", "2027-03-01"))
                .expectStatus().isCreated().expectBody(TaskResponse.class).returnResult().getResponseBody();

        get(ada, "/api/v1/focus/sessions/current").expectStatus().isNoContent();

        SessionResponse started = body(post(ada, "/api/v1/focus/sessions",
                Map.of("taskId", task.id(), "plannedMinutes", 25)).expectStatus().isCreated());
        assertThat(started.status()).isEqualTo(FocusStatus.RUNNING);
        assertThat(started.taskId()).isEqualTo(task.id());
        assertThat(started.plannedMinutes()).isEqualTo(25);
        assertThat(started.serverTime()).isNotNull();

        assertThat(body(get(ada, "/api/v1/focus/sessions/current").expectStatus().isOk()).id()).isEqualTo(started.id());

        String base = "/api/v1/focus/sessions/" + started.id();
        assertThat(body(post(ada, base + "/pause", null).expectStatus().isOk()).status()).isEqualTo(FocusStatus.PAUSED);
        post(ada, base + "/pause", null).expectStatus().isEqualTo(409);
        assertThat(body(post(ada, base + "/resume", null).expectStatus().isOk()).status()).isEqualTo(FocusStatus.RUNNING);

        SessionResponse ended = body(post(ada, base + "/end", null).expectStatus().isOk());
        assertThat(ended.status()).isEqualTo(FocusStatus.COMPLETED);
        assertThat(ended.endedAt()).isNotNull();
        assertThat(ended.focusedSeconds()).isGreaterThanOrEqualTo(0);
        get(ada, "/api/v1/focus/sessions/current").expectStatus().isNoContent();
        post(ada, base + "/end", null).expectStatus().isEqualTo(409);
    }

    @Test
    void onlyOneSessionInProgressPerUser() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        SessionResponse first = body(post(ada, "/api/v1/focus/sessions", Map.of()).expectStatus().isCreated());
        post(ada, "/api/v1/focus/sessions", Map.of()).expectStatus().isEqualTo(409);

        // Paused still counts as in progress.
        post(ada, "/api/v1/focus/sessions/" + first.id() + "/pause", null).expectStatus().isOk();
        post(ada, "/api/v1/focus/sessions", null).expectStatus().isEqualTo(409);

        // Other users are unaffected.
        post(bob, "/api/v1/focus/sessions", null).expectStatus().isCreated();

        post(ada, "/api/v1/focus/sessions/" + first.id() + "/end", null).expectStatus().isOk();
        post(ada, "/api/v1/focus/sessions", null).expectStatus().isCreated();
    }

    @Test
    void sessionsAreOwnedByTheirUser() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        TaskResponse adasTask = post(ada, "/api/v1/tasks", Map.of("title", "Private", "plannedDate", "2027-03-01"))
                .expectStatus().isCreated().expectBody(TaskResponse.class).returnResult().getResponseBody();
        SessionResponse adas = body(post(ada, "/api/v1/focus/sessions", null).expectStatus().isCreated());

        get(bob, "/api/v1/focus/sessions/" + adas.id()).expectStatus().isNotFound();
        post(bob, "/api/v1/focus/sessions/" + adas.id() + "/end", null).expectStatus().isNotFound();
        post(bob, "/api/v1/focus/sessions", Map.of("taskId", adasTask.id())).expectStatus().isNotFound();
        post(bob, "/api/v1/focus/sessions", Map.of("plannedMinutes", 0)).expectStatus().isBadRequest();
    }

    @Test
    void staleSessionsAreAbandonedAndFreeTheUserToStartAgain() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        SessionResponse adas = body(post(ada, "/api/v1/focus/sessions", null).expectStatus().isCreated());
        SessionResponse bobs = body(post(bob, "/api/v1/focus/sessions", null).expectStatus().isCreated());
        post(bob, "/api/v1/focus/sessions/" + bobs.id() + "/pause", null).expectStatus().isOk();

        StaleSessionJob soon = new StaleSessionJob(sessions, new FocusProperties(Duration.ofHours(3)),
                Clock.fixed(Instant.now().plus(Duration.ofHours(1)), ZoneOffset.UTC), events);
        StaleSessionJob later = new StaleSessionJob(sessions, new FocusProperties(Duration.ofHours(3)),
                Clock.fixed(Instant.now().plus(Duration.ofHours(4)), ZoneOffset.UTC), events);

        tx.executeWithoutResult(s -> soon.abandonStaleSessions());
        assertThat(sessions.findById(adas.id()).orElseThrow().getStatus()).isEqualTo(FocusStatus.RUNNING);

        tx.executeWithoutResult(s -> later.abandonStaleSessions());
        assertThat(sessions.findById(adas.id()).orElseThrow().getStatus()).isEqualTo(FocusStatus.ABANDONED);
        assertThat(sessions.findById(bobs.id()).orElseThrow().getStatus()).isEqualTo(FocusStatus.ABANDONED);

        get(ada, "/api/v1/focus/sessions/current").expectStatus().isNoContent();
        post(ada, "/api/v1/focus/sessions", null).expectStatus().isCreated();
    }
}
