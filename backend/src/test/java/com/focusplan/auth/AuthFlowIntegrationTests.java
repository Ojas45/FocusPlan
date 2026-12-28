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

    @Autowired org.springframework.jdbc.core.simple.JdbcClient jdbc;
    @Autowired RefreshTokenCleanupJob cleanup;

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

        // Once the new token has been used, replaying the old one is treated as theft and ends every session.
        TokenResponse third = refresh(second.refreshToken()).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        refresh(first.refreshToken()).expectStatus().isUnauthorized();
        refresh(third.refreshToken()).expectStatus().isUnauthorized();

        // Logging out one session leaves another (e.g. a second device) working.
        TokenResponse fresh = login("grace@example.com", "correct horse battery");
        TokenResponse otherDevice = login("grace@example.com", "correct horse battery");
        rest.post().uri("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("refreshToken", fresh.refreshToken()))
                .exchange().expectStatus().isNoContent();
        refresh(fresh.refreshToken()).expectStatus().isUnauthorized();
        refresh(otherDevice.refreshToken()).expectStatus().isOk();
    }

    @Test
    void aLostReplyDoesNotEndTheSessionButASharedTokenDoes() {
        rest.post().uri("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "lost@example.com", "password", "correct horse battery", "timezone", "UTC"))
                .exchange().expectStatus().isCreated();
        TokenResponse first = login("lost@example.com", "correct horse battery");

        // Two replies in a row never arrive; the browser still has the first token.
        TokenResponse lost = refreshed(first);
        refreshed(first);
        TokenResponse arrived = refreshed(first);
        TokenResponse later = refreshed(arrived);

        // Someone turning up with a "lost" token means it leaked: everyone is logged out.
        refresh(lost.refreshToken()).expectStatus().isUnauthorized();
        refresh(later.refreshToken()).expectStatus().isUnauthorized();
    }

    @Test
    void cleanupKeepsATokenWhoseReplacementWasNeverUsed() {
        rest.post().uri("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "away@example.com", "password", "correct horse battery", "timezone", "UTC"))
                .exchange().expectStatus().isCreated();
        TokenResponse first = login("away@example.com", "correct horse battery");
        TokenResponse second = refreshed(first);
        refreshed(second); // This reply is lost, and the browser stays away for a few days.
        jdbc.sql("UPDATE refresh_tokens SET revoked_at = revoked_at - interval '5 days' WHERE revoked_at IS NOT NULL").update();

        cleanup.deleteOldTokens();

        assertThat(jdbc.sql("SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = :hash")
                .param("hash", RefreshTokenService.hash(first.refreshToken())).query(Long.class).single()).isZero();
        refresh(second.refreshToken()).expectStatus().isOk();
    }

    private TokenResponse refreshed(TokenResponse tokens) {
        return refresh(tokens.refreshToken()).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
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
