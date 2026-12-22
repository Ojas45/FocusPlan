package com.focusplan.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.auth.FirebaseTokens.FirebaseIdentity;
import com.focusplan.common.error.ForbiddenException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.support.IntegrationTest;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/** Firebase sign-ins over HTTP against Postgres, with only the check of Firebase's signature faked. */
@TestPropertySource(properties = "app.rate-limit.enabled=true")
class FirebaseLoginIntegrationTests extends IntegrationTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired JdbcClient jdbc;
    @Autowired com.focusplan.common.ratelimit.RateLimiter rateLimiter;
    @MockitoBean FirebaseTokens firebase;

    private final String email = "f-" + UUID.randomUUID() + "@gmail.com";
    private final String uid = "uid-" + UUID.randomUUID();

    private ResponseSpec call(String path, Map<String, String> body) {
        rateLimiter.reset(RateLimit.SIGNUP_PER_IP, "127.0.0.1");
        rateLimiter.reset(RateLimit.LOGIN_PER_IP, "127.0.0.1");
        return rest.post().uri("/api/v1/auth/" + path).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private ResponseSpec firebaseLogin(boolean googleOwned) {
        when(firebase.verify("token")).thenReturn(new FirebaseIdentity(uid, email, googleOwned, Instant.now()));
        return call("firebase", Map.of("idToken", "token", "timezone", "Asia/Kolkata"));
    }

    private ResponseSpec passwordLogin(String password) {
        return call("login", Map.of("email", email, "password", password));
    }

    /** An account from before Firebase (which is off by default for the mock). */
    private void olderAccount() {
        call("signup", Map.of("email", email, "password", PASSWORD, "timezone", "UTC")).expectStatus().isCreated();
    }

    private static TokenResponse tokens(ResponseSpec response) {
        return response.expectStatus().isOk().expectBody(TokenResponse.class).returnResult().getResponseBody();
    }

    private ResponseSpec delete(TokenResponse session, Map<String, String> body) {
        return rest.method(HttpMethod.DELETE).uri("/api/v1/users/me")
                .header("Authorization", "Bearer " + session.accessToken())
                .contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private long count() {
        return jdbc.sql("SELECT COUNT(*) FROM users WHERE email = :e").param("e", email).query(Long.class).single();
    }

    @Test
    void createsOneAccountForAPersonAndLogsThemIn() {
        TokenResponse first = tokens(firebaseLogin(false));
        rest.get().uri("/api/v1/users/me").header("Authorization", "Bearer " + first.accessToken()).exchange()
                .expectStatus().isOk().expectBody()
                .jsonPath("$.email").isEqualTo(email)
                .jsonPath("$.timezone").isEqualTo("Asia/Kolkata")
                .jsonPath("$.hasPassword").isEqualTo(false);
        tokens(firebaseLogin(false));
        assertThat(count()).isEqualTo(1);
        call("refresh", Map.of("refreshToken", first.refreshToken())).expectStatus().isOk();
    }

    @Test
    void anUnverifiedEmailGetsNoAccount() {
        when(firebase.verify("token")).thenThrow(new ForbiddenException(FirebaseTokens.UNVERIFIED));
        call("firebase", Map.of("idToken", "token", "timezone", "UTC")).expectStatus().isForbidden();
        assertThat(count()).isZero();
    }

    @Test
    void withFirebaseOnTheOldSignupIsClosedAndTheConfigIsPublic() {
        when(firebase.enabled()).thenReturn(true);
        when(firebase.projectId()).thenReturn("proj");
        when(firebase.apiKey()).thenReturn("public-key");
        call("signup", Map.of("email", email, "password", PASSWORD, "timezone", "UTC")).expectStatus().isForbidden();
        assertThat(count()).isZero();
        rest.get().uri("/api/v1/auth/config").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.firebase.projectId").isEqualTo("proj");
    }

    @Test
    void olderAccountsKeepTheirPasswordLogin() {
        olderAccount();
        when(firebase.enabled()).thenReturn(true);
        passwordLogin(PASSWORD).expectStatus().isOk();
        call("signup-check", Map.of("email", email.toUpperCase())).expectStatus().isEqualTo(409);
        call("signup-check", Map.of("email", "free-" + email)).expectStatus().isNoContent();
    }

    @Test
    void aConfirmationLinkAloneNeverOpensAnOlderAccount() {
        olderAccount();
        firebaseLogin(false).expectStatus().isEqualTo(409);
        passwordLogin(PASSWORD).expectStatus().isOk();
    }

    @Test
    void googleTakesOverAnOlderAccountAndLocksOutItsPassword() {
        olderAccount();
        TokenResponse earlier = tokens(passwordLogin(PASSWORD));
        tokens(firebaseLogin(true));
        assertThat(count()).isEqualTo(1);
        passwordLogin(PASSWORD).expectStatus().isUnauthorized();
        call("refresh", Map.of("refreshToken", earlier.refreshToken())).expectStatus().isUnauthorized();
    }

    @Test
    void tryingOurLoginFirstDoesNotLockOutFirebaseUsers() {
        tokens(firebaseLogin(false));
        for (int i = 0; i < RateLimit.LOGIN_FAILURES_PER_EMAIL.max() + 2; i++) {
            passwordLogin(PASSWORD).expectStatus().isUnauthorized()
                    .expectBody().jsonPath("$.detail").isEqualTo(AuthService.INVALID_CREDENTIALS);
        }
    }

    @Test
    void deletingNeedsAFreshSignInByTheSamePerson() {
        TokenResponse session = tokens(firebaseLogin(false));
        when(firebase.verify("stale"))
                .thenReturn(new FirebaseIdentity(uid, email, false, Instant.now().minusSeconds(3600)));
        when(firebase.verify("other")).thenReturn(new FirebaseIdentity("someone", "x@y.z", false, Instant.now()));

        delete(session, Map.of("password", "x")).expectStatus().isBadRequest();
        delete(session, Map.of("firebaseToken", "stale")).expectStatus().isBadRequest();
        delete(session, Map.of("firebaseToken", "other")).expectStatus().isBadRequest();
        assertThat(count()).isEqualTo(1);
        delete(session, Map.of("firebaseToken", "token")).expectStatus().isNoContent();
        assertThat(count()).isZero();
    }
}
