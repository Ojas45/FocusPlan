package com.focusplan.common.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.support.IntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/** Metrics, and every sign-in endpoint's rate limit. */
@TestPropertySource(properties = {"management.defaults.metrics.export.enabled=true",
        "management.prometheus.metrics.export.enabled=true", "app.metrics.token=scrape-token",
        "app.rate-limit.enabled=true"})
class MetricsIntegrationTests extends IntegrationTest {

    @Autowired MeterRegistry registry;

    private ResponseSpec scrape(String authorization) {
        return rest.get().uri("/actuator/prometheus").headers(h -> {
            if (authorization != null) h.set("Authorization", authorization);
        }).exchange();
    }

    private String metrics() {
        return scrape("Bearer scrape-token").expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
    }

    private ResponseSpec auth(String path, Map<String, String> body) {
        return rest.post().uri("/api/v1/auth/" + path).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    @Test
    void onlyTheScrapeTokenReadsMetrics() {
        TestUser user = newUser();
        scrape(null).expectStatus().isUnauthorized();
        scrape("Bearer wrong").expectStatus().isUnauthorized();
        scrape(user.bearer()).expectStatus().isUnauthorized();
        assertThat(metrics())
                .contains("http_server_requests_seconds_bucket", "jvm_memory_used_bytes", "hikaricp_connections_active",
                        "focusplan_users", "focusplan_events_pending", "focusplan_focus_sessions_active",
                        "focusplan_logins_total{application=\"focusplan\",method=\"password\",result=\"success\"}")
                .doesNotContain(user.email());
    }

    @Test
    void failedLoginsAreCountedWhetherOrNotTheAccountExists() {
        TestUser user = newUser();
        double before = failedLogins();
        for (String email : new String[] {user.email(), "nobody-here@example.com"}) {
            auth("login", Map.of("email", email, "password", "not the password")).expectStatus().isUnauthorized();
        }
        assertThat(failedLogins()).isEqualTo(before + 2);
    }

    private double failedLogins() {
        return registry.counter("focusplan.logins", "method", "password", "result", "failure").count();
    }

    @Test
    void otherActuatorEndpointsStayClosed() {
        for (String path : new String[] {"env", "beans", "metrics", "heapdump"}) {
            rest.get().uri("/actuator/" + path).header("Authorization", "Bearer scrape-token").exchange()
                    .expectStatus().isUnauthorized();
        }
    }

    @Test
    void everySignInEndpointIsLimitedAndCounted() {
        Map<String, RateLimit> limits = Map.of("signup-check", RateLimit.SIGNUP_PER_IP, "refresh", RateLimit.REFRESH_PER_IP,
                "logout", RateLimit.LOGOUT_PER_IP, "firebase", RateLimit.LOGIN_PER_IP);
        limits.forEach((path, limit) -> {
            Map<String, String> body = switch (path) {
                case "signup-check" -> Map.of("email", "nobody@example.com");
                case "firebase" -> Map.of("idToken", "x", "timezone", "UTC");
                default -> Map.of("refreshToken", "x");
            };
            for (int i = 0; i < limit.max(); i++) auth(path, body);
            auth(path, body).expectStatus().isEqualTo(429).expectHeader().exists("Retry-After");
            assertThat(metrics()).contains("focusplan_rate_limited_total{application=\"focusplan\",limit=\"" + limit.name() + "\"}");
        });
        rest.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "nobody@example.com", "password", "x")).exchange().expectStatus().isEqualTo(429);
    }
}
