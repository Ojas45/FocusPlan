package com.focusplan.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

class DeleteAccountIntegrationTests extends IntegrationTest {

    @Autowired JdbcClient jdbc;

    private org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec deleteMe(TestUser user, String password) {
        return rest.method(org.springframework.http.HttpMethod.DELETE).uri("/api/v1/users/me")
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("password", password)).exchange();
    }

    private long rows(String table, TestUser user) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE user_id = :id").param("id", user.id())
                .query(Long.class).single();
    }

    @Test
    void deletesTheAccountAndEverythingInIt() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        String goalId = post(ada, "/api/v1/goals", Map.of("title", "Ship", "color", "petrol"))
                .expectStatus().isCreated().expectBody(Map.class).returnResult().getResponseBody().get("id").toString();
        String taskId = post(ada, "/api/v1/tasks", Map.of("title", "Write", "plannedDate", "2027-03-01", "goalId", goalId))
                .expectStatus().isCreated().expectBody(Map.class).returnResult().getResponseBody().get("id").toString();
        post(ada, "/api/v1/time-blocks", Map.of("title", "Deep work", "startAt", "2027-03-01T09:00:00Z",
                "endAt", "2027-03-01T10:00:00Z", "taskId", taskId)).expectStatus().isCreated();
        post(ada, "/api/v1/focus/sessions", Map.of("taskId", taskId)).expectStatus().isCreated();
        post(bob, "/api/v1/tasks", Map.of("title", "Bob's", "plannedDate", "2027-03-01")).expectStatus().isCreated();

        deleteMe(ada, "correct horse battery").expectStatus().isNoContent();

        for (String table : new String[] {"goals", "tasks", "time_blocks", "focus_sessions", "refresh_tokens"}) {
            assertThat(rows(table, ada)).as(table).isZero();
        }
        assertThat(jdbc.sql("SELECT COUNT(*) FROM users WHERE id = :id").param("id", ada.id()).query(Long.class).single())
                .isZero();
        assertThat(rows("tasks", bob)).isEqualTo(1);

        // The account is gone: its email can't log in, and can be used to sign up again.
        rest.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", ada.email(), "password", "correct horse battery")).exchange()
                .expectStatus().isUnauthorized();
        rest.post().uri("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", ada.email(), "password", "a new password", "timezone", "UTC")).exchange()
                .expectStatus().isCreated();
    }

    @Test
    void needsTheRightPassword() {
        TestUser ada = newUser();
        deleteMe(ada, "not my password").expectStatus().isBadRequest()
                .expectBody().jsonPath("$.detail").isEqualTo("That password isn't right");
        deleteMe(ada, "").expectStatus().isBadRequest();
        get(ada, "/api/v1/users/me").expectStatus().isOk();
        rest.method(org.springframework.http.HttpMethod.DELETE).uri("/api/v1/users/me")
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("password", "x")).exchange()
                .expectStatus().isUnauthorized();
    }
}
