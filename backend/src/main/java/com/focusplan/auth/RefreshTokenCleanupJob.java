package com.focusplan.auth;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes refresh tokens that expired or were revoked more than a day ago, so the table doesn't grow forever. */
@Component
public class RefreshTokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupJob.class);
    /** Kept a little while after revocation so reuse of a just-rotated token is still recognised as theft. */
    private static final Duration GRACE = Duration.ofDays(1);

    private final RefreshTokenRepository tokens;
    private final Clock clock;

    public RefreshTokenCleanupJob(RefreshTokenRepository tokens, Clock clock) {
        this.tokens = tokens;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.auth.token-cleanup-cron:0 17 * * * *}", zone = "UTC")
    @Transactional
    public void deleteOldTokens() {
        int deleted = tokens.deleteExpiredOrRevokedBefore(clock.instant().minus(GRACE));
        if (deleted > 0) {
            log.info("Deleted {} old refresh token(s)", deleted);
        }
    }
}
