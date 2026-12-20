package com.focusplan.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.user.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;

class AccessTokenServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private final JwtConfig config = new JwtConfig();
    private final AuthProperties props = new AuthProperties(SECRET, "focusplan", null, null);
    private final SecretKey key = config.jwtSigningKey(props);
    private final User user = new User("a@b.com", "hash", "UTC", NOW);

    private AccessTokenService serviceAt(Instant now) {
        return new AccessTokenService(config.jwtEncoder(key), props, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void tokenCarriesUserIdIssuerAndFifteenMinuteExpiry() {
        AccessTokenService.AccessToken token = serviceAt(NOW).issue(user);

        Jwt jwt = config.jwtDecoder(key, props, Clock.fixed(NOW, ZoneOffset.UTC)).decode(token.value());
        assertThat(jwt.getSubject()).isEqualTo(user.getId().toString());
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("focusplan");
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void decoderRejectsExpiredToken() {
        String token = serviceAt(NOW).issue(user).value();
        // Past expiry plus Spring's default 60s clock skew allowance.
        Clock later = Clock.fixed(NOW.plus(Duration.ofMinutes(17)), ZoneOffset.UTC);

        assertThatThrownBy(() -> config.jwtDecoder(key, props, later).decode(token))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void decoderRejectsTokenSignedWithAnotherKey() {
        String token = serviceAt(NOW).issue(user).value();
        SecretKey otherKey = config.jwtSigningKey(new AuthProperties("another-secret-another-secret-123", null, null, null));

        assertThatThrownBy(() -> config.jwtDecoder(otherKey, props, Clock.fixed(NOW, ZoneOffset.UTC)).decode(token))
                .isInstanceOf(org.springframework.security.oauth2.jwt.JwtException.class);
    }

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> config.jwtSigningKey(new AuthProperties("too-short", null, null, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void blankSecretGeneratesRandomKey() {
        assertThat(config.jwtSigningKey(new AuthProperties("", null, null, null)).getEncoded()).hasSize(32);
    }

    @Test
    void productionRefusesToStartWithoutASecret() {
        assertThatThrownBy(() -> config.jwtSigningKey(new AuthProperties(" ", null, null, null, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET must be set");
    }
}
