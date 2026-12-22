package com.focusplan.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.ForbiddenException;
import com.focusplan.common.error.ServiceUnavailableException;
import com.focusplan.common.error.UnauthorizedException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

class FirebaseTokensTest {

    private static final Instant SIGNED_IN = Instant.parse("2027-01-01T10:00:00Z");

    private static FirebaseTokens.FirebaseIdentity verify(Consumer<Jwt.Builder> change) {
        Jwt.Builder token = Jwt.withTokenValue("t").header("alg", "RS256").issuer("https://securetoken.google.com/proj")
                .audience(List.of("proj")).subject("uid-1").claim("auth_time", SIGNED_IN)
                .claim("email", "Ada@Gmail.com").claim("email_verified", true)
                .claim("firebase", Map.of("sign_in_provider", "google.com"));
        change.accept(token);
        Jwt jwt = token.build();
        return new FirebaseTokens("proj", "key", t -> jwt).verify("t");
    }

    @Test
    void readsTheIdentity() {
        assertThat(verify(t -> {}))
                .isEqualTo(new FirebaseTokens.FirebaseIdentity("uid-1", "ada@gmail.com", true, SIGNED_IN));
        assertThat(verify(t -> t.claim("email", "ada@work.example")).googleOwned()).isFalse();
        assertThat(verify(t -> t.claim("firebase", Map.of("sign_in_provider", "password"))).googleOwned()).isFalse();
        assertThat(verify(t -> t.claims(c -> c.remove("firebase"))).googleOwned()).isFalse();
    }

    @Test
    void refusesOtherProjectsAndIncompleteTokens() {
        List<Consumer<Jwt.Builder>> bad = List.of(
                t -> t.audience(List.of("another")),
                t -> t.issuer("https://securetoken.google.com/another"),
                t -> t.claims(c -> c.remove("sub")),
                t -> t.claims(c -> c.remove("email")),
                t -> t.claims(c -> c.remove("auth_time")));
        for (Consumer<Jwt.Builder> change : bad) {
            assertThatThrownBy(() -> verify(change)).isInstanceOf(UnauthorizedException.class);
        }
    }

    @Test
    void refusesUnverifiedEmails() {
        assertThatThrownBy(() -> verify(t -> t.claim("email_verified", false))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> verify(t -> t.claims(c -> c.remove("email_verified"))))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void tellsABadTokenFromAnUnreachableGoogleAndFromBeingOff() {
        assertThatThrownBy(() -> new FirebaseTokens("p", "k", t -> { throw new BadJwtException("x"); }).verify("t"))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> new FirebaseTokens("p", "k", t -> { throw new JwtException("x"); }).verify("t"))
                .isInstanceOf(ServiceUnavailableException.class);
        FirebaseTokens off = new FirebaseTokens("", " ");
        assertThat(off.enabled()).isFalse();
        assertThatThrownBy(() -> off.verify("t")).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> new FirebaseTokens("p", "")).isInstanceOf(IllegalStateException.class);
    }
}
