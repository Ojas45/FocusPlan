package com.focusplan.auth;

import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.user.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opaque refresh tokens. Only a SHA-256 hash is stored; each token can be used once and is
 * replaced on use. If the reply with the replacement never arrives (the page was closed or reloaded
 * while the server was waking up), the browser still holds the old token, so that one works again as
 * long as its replacement is unused; the replacement is then dead. Any other reuse is treated as
 * theft: every active token for that user is revoked, forcing a fresh login. So if a thief and the
 * owner both hold a token, whichever comes back second ends both sessions. A logged-out token is
 * simply refused.
 */
@Service
public class RefreshTokenService {

    public record IssuedRefreshToken(String value, Instant expiresAt) {}

    public record Rotation(User user, IssuedRefreshToken token) {}

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int TOKEN_BYTES = 32;
    static final String INVALID = "Invalid or expired refresh token";

    private final RefreshTokenRepository tokens;
    private final AuthProperties props;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository tokens, AuthProperties props, Clock clock) {
        this.tokens = tokens;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public IssuedRefreshToken issue(User user) {
        return create(user, clock.instant()).issued;
    }

    /** Consumes {@code rawToken} and returns its replacement. Rolls back nothing on reuse detection. */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Rotation rotate(String rawToken) {
        Instant now = clock.instant();
        RefreshToken current = tokens.findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(() -> new UnauthorizedException(INVALID));

        if (current.wasRotated() && !current.isExpired(now)) {
            RefreshToken unused = tokens.findByIdForUpdate(current.getReplacedBy())
                    .filter(t -> !t.isRevoked()).orElse(null);
            if (unused != null) {
                unused.supersede(now);
                return replace(current, now);
            }
        }
        if (current.wasRotated() || current.isSuperseded()) {
            User user = current.getUser();
            int revoked = tokens.revokeAllActiveForUser(user.getId(), now);
            log.warn("Refresh token reuse detected for user {}; revoked {} active token(s)", user.getId(), revoked);
            throw new UnauthorizedException(INVALID);
        }
        if (current.isRevoked() || current.isExpired(now)) {
            // Logged out, revoked by reuse detection, or expired: refuse without touching other sessions.
            throw new UnauthorizedException(INVALID);
        }

        return replace(current, now);
    }

    private Rotation replace(RefreshToken current, Instant now) {
        Created next = create(current.getUser(), now);
        current.replaceWith(next.entity, now);
        return new Rotation(current.getUser(), next.issued);
    }

    /** Revokes {@code rawToken} if it exists. Unknown or already-revoked tokens are ignored. */
    @Transactional
    public void revoke(String rawToken) {
        tokens.findByTokenHash(hash(rawToken)).ifPresent(t -> t.revoke(clock.instant()));
    }

    private record Created(RefreshToken entity, IssuedRefreshToken issued) {}

    private Created create(User user, Instant now) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = now.plus(props.refreshTokenTtl());
        RefreshToken entity = tokens.save(new RefreshToken(user, hash(raw), now, expiresAt));
        return new Created(entity, new IssuedRefreshToken(raw, expiresAt));
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
