package com.focusplan.auth;

import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/** Rate limits switched on, against the real app and database. */
@TestPropertySource(properties = "app.rate-limit.enabled=true")
class RateLimitIntegrationTests extends IntegrationTest {

    private org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec login(String email, String password) {
        return rest.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password)).exchange();
    }

    @Test
    void fiveWrongPasswordsLockTheAccountForAWhileEvenWithTheRightOne() {
        TestUser ada = newUser();
        for (int i = 0; i < RateLimit.LOGIN_FAILURES_PER_EMAIL.max(); i++) {
            login(ada.email(), "wrong password " + i).expectStatus().isUnauthorized();
        }
        login(ada.email(), "correct horse battery")
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After")
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.detail").isEqualTo("Too many attempts. Please wait a few minutes and try again.");
        // Email case doesn't get around it.
        login(ada.email().toUpperCase(), "correct horse battery").expectStatus().isEqualTo(429);

        // Other accounts are unaffected.
        TestUser bob = newUser();
        login(bob.email(), "correct horse battery").expectStatus().isOk();
    }

    @Test
    void aSuccessfulLoginClearsEarlierFailures() {
        TestUser ada = newUser();
        for (int i = 0; i < RateLimit.LOGIN_FAILURES_PER_EMAIL.max() - 1; i++) {
            login(ada.email(), "typo " + i).expectStatus().isUnauthorized();
        }
        login(ada.email(), "correct horse battery").expectStatus().isOk();
        for (int i = 0; i < RateLimit.LOGIN_FAILURES_PER_EMAIL.max() - 1; i++) {
            login(ada.email(), "typo again " + i).expectStatus().isUnauthorized();
        }
        login(ada.email(), "correct horse battery").expectStatus().isOk();
    }
}
