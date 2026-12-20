package com.focusplan.support;

import com.focusplan.TestcontainersConfiguration;
import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.user.UserResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Base for full-app HTTP tests against Postgres 16. Every test gets fresh users with unique emails,
 * so tests never depend on each other's data.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class IntegrationTest {

    @Autowired
    protected RestTestClient rest;

    /** A signed-up, logged-in user. */
    public record TestUser(UUID id, String email, String accessToken) {
        public String bearer() {
            return "Bearer " + accessToken;
        }
    }

    protected TestUser newUser(String timezone) {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        String password = "correct horse battery";
        UserResponse user = rest.post().uri("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password, "timezone", timezone))
                .exchange().expectStatus().isCreated()
                .expectBody(UserResponse.class).returnResult().getResponseBody();
        TokenResponse tokens = rest.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange().expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        return new TestUser(user.id(), email, tokens.accessToken());
    }

    protected TestUser newUser() {
        return newUser("UTC");
    }

    protected RestTestClient.ResponseSpec get(TestUser user, String uri) {
        return rest.get().uri(uri).header("Authorization", user.bearer()).exchange();
    }

    protected RestTestClient.ResponseSpec post(TestUser user, String uri, Object body) {
        RestTestClient.RequestBodySpec spec = rest.post().uri(uri).header("Authorization", user.bearer());
        return body == null ? spec.exchange() : spec.contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    protected RestTestClient.ResponseSpec put(TestUser user, String uri, Object body) {
        return rest.put().uri(uri).header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    protected RestTestClient.ResponseSpec delete(TestUser user, String uri) {
        return rest.delete().uri(uri).header("Authorization", user.bearer()).exchange();
    }
}
