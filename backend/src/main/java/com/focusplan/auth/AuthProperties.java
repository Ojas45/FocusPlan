package com.focusplan.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * @param jwtSecret       HMAC key for signing access tokens, at least 32 bytes. When blank, a random
 *                        key is generated at startup (dev only: tokens stop working after a restart).
 * @param issuer          {@code iss} claim put in and required on access tokens
 * @param accessTokenTtl  lifetime of a JWT access token
 * @param refreshTokenTtl lifetime of a refresh token
 * @param requireSecret   refuse to start without {@code jwtSecret} instead of generating one (on in production)
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        String jwtSecret, String issuer, Duration accessTokenTtl, Duration refreshTokenTtl, boolean requireSecret) {

    @ConstructorBinding
    public AuthProperties {
        issuer = issuer == null || issuer.isBlank() ? "focusplan" : issuer;
        accessTokenTtl = accessTokenTtl == null ? Duration.ofMinutes(15) : accessTokenTtl;
        refreshTokenTtl = refreshTokenTtl == null ? Duration.ofDays(30) : refreshTokenTtl;
    }

    public AuthProperties(String jwtSecret, String issuer, Duration accessTokenTtl, Duration refreshTokenTtl) {
        this(jwtSecret, issuer, accessTokenTtl, refreshTokenTtl, false);
    }
}
