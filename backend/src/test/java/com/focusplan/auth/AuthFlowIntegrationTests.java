package com.focusplan.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.TestcontainersConfiguration;
import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.user.UserResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The real auth flow over HTTP against Postgres 16: signup → login → me. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class AuthFlowIntegrationTests {

    @Autowired RestTestClient rest;
    @Autowired RefreshTokenRepository refreshTokens;

    @Test
    void signupThenLoginThenMe() {
        UserResponse created = rest.post().uri("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "Ada@Example.com", "password", "correct horse battery", "timezone", "Asia/Kolkata"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(UserResponse.class).returnResult().getResponseBody();
        assertThat(created.email()).isEqualTo("ada@example.com");

        // Same email in another case is still taken.
        rest.post().uri("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "ADA@example.com", "password", "another password", "timezone", "UTC"))
                .exchange()
                .expectStatus().isEqualTo(409);

        rest.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "ada@example.com", "password", "wrong password"))
                .exchange()
                .expectStatus().isUnauthorized();

        TokenResponse tokens = rest.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "ada@example.com", "password", "correct horse battery"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        assertThat(tokens.tokenType()).isEqualTo("Bearer");
        assertThat(tokens.expiresIn()).isBetween(890L, 900L);
        assertThat(refreshTokens.findByTokenHash(tokens.refreshToken())).as("raw token is not stored").isEmpty();
        assertThat(refreshTokens.findByTokenHash(RefreshTokenService.hash(tokens.refreshToken()))).isPresent();

        UserResponse me = rest.get().uri("/api/v1/users/me")
                .header("Authorization", "Bearer " + tokens.accessToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody(UserResponse.class).returnResult().getResponseBody();
        assertThat(me.id()).isEqualTo(created.id());
        assertThat(me.email()).isEqualTo("ada@example.com");
        assertThat(me.timezone()).isEqualTo("Asia/Kolkata");
    }

    @Test
    void refreshRotatesReuseRevokesEverythingAndLogoutEndsTheSession() {
        rest.post().uri("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "grace@example.com", "password", "correct horse battery", "timezone", "UTC"))
                .exchange().expectStatus().isCreated();
        TokenResponse first = login("grace@example.com", "correct horse battery");

        TokenResponse second = refresh(first.refreshToken()).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());

        // Replaying the used token is treated as theft: it fails and kills the newer token too.
        refresh(first.refreshToken()).expectStatus().isUnauthorized();
        refresh(second.refreshToken()).expectStatus().isUnauthorized();

        // Logging out one session leaves another (e.g. a second device) working.
        TokenResponse fresh = login("grace@example.com", "correct horse battery");
        TokenResponse otherDevice = login("grace@example.com", "correct horse battery");
        rest.post().uri("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("refreshToken", fresh.refreshToken()))
                .exchange().expectStatus().isNoContent();
        refresh(fresh.refreshToken()).expectStatus().isUnauthorized();
        refresh(otherDevice.refreshToken()).expectStatus().isOk();
    }

    private TokenResponse login(String email, String password) {
        return rest.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange().expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
    }

    private RestTestClient.ResponseSpec refresh(String refreshToken) {
        return rest.post().uri("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("refreshToken", refreshToken))
                .exchange();
    }
}
