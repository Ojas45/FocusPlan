package com.focusplan;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The prod profile boots with its settings coming from the environment, and hides the API docs. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "DB_URL=unused-overridden-by-testcontainers", "DB_USERNAME=unused", "DB_PASSWORD=unused",
            "REDIS_URL=redis://unused-overridden-by-testcontainers:6379",
            "JWT_SECRET=prod-profile-test-secret-0123456789abcdef",
            "CORS_ALLOWED_ORIGINS=https://focusplan.example,https://focusplan-*.vercel.app"
        })
@ActiveProfiles("prod")
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class ProdProfileTests {

    @Autowired RestTestClient rest;
    @Autowired AppProperties props;

    @Test
    void readsCorsOriginsFromTheEnvironment() {
        assertThat(props.cors().allowedOrigins())
                .containsExactly("https://focusplan.example", "https://focusplan-*.vercel.app");
    }

    @Test
    void allowsTheFrontendOriginsIncludingPreviews() {
        rest.options().uri("/api/v1/auth/login")
                .header("Origin", "https://focusplan-git-feature-x.vercel.app")
                .header("Access-Control-Request-Method", "POST")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "https://focusplan-git-feature-x.vercel.app");
        rest.options().uri("/api/v1/auth/login")
                .header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "POST")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void metricsAreClosedUntilATokenIsSet() {
        rest.get().uri("/actuator/prometheus").exchange().expectStatus().isUnauthorized();
        rest.get().uri("/actuator/prometheus").header("Authorization", "Bearer ").exchange().expectStatus().isUnauthorized();
        rest.get().uri("/actuator/prometheus").header("Authorization", "Bearer local-metrics-token").exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void hidesApiDocsAndKeepsHealthPublic() {
        rest.get().uri("/actuator/health").exchange().expectStatus().isOk();
        rest.get().uri("/v3/api-docs").exchange().expectStatus().value(s -> assertThat(s).isIn(401, 404));
    }
}
