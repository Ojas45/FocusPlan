package com.focusplan.user;

import com.focusplan.auth.FirebaseTokens;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    static final String WRONG_PASSWORD = "That password isn't right";

    static final String WRONG_LOGIN = "That isn't the login for this account";

    static final String SIGN_IN_AGAIN = "Sign in again to confirm it's you";
    /** How recent a Firebase sign-in must be to stand in for typing the password. */
    private static final Duration FRESH = Duration.ofMinutes(5);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher events;
    private final FirebaseTokens firebase;
    private final Clock clock;
    private final SiteOwner siteOwner;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder, RateLimiter rateLimiter,
            ApplicationEventPublisher events, FirebaseTokens firebase, Clock clock,
            SiteOwner siteOwner) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.firebase = firebase;
        this.clock = clock;
        this.siteOwner = siteOwner;
    }

    @Transactional(readOnly = true)
    public UserResponse getById(UUID id) {
        return users.findById(id)
                .map(user -> UserResponse.from(user, siteOwner.is(user.getEmail())))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    /** The user's own time zone; "today" and day boundaries are always computed in it. */
    @Transactional(readOnly = true)
    public ZoneId zoneOf(UUID id) {
        return users.findTimezoneById(id)
                .map(ZoneId::of)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    /**
     * Deletes the user. The database cascades to their refresh tokens, goals, tasks, time blocks and
     * focus sessions, so nothing of theirs is left behind. Accounts without a password here
     * confirm by signing in to Firebase again. A wrong answer is a 400, not a 401, so the
     * client doesn't mistake it for an expired session.
     */
    @Transactional
    public void deleteAccount(UUID id, String password, String firebaseToken) {
        rateLimiter.consume(RateLimit.DELETE_ACCOUNT_PER_USER, id.toString());
        User user = users.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!user.hasPassword()) {
            confirmWithFirebase(user, firebaseToken);
        } else if (!passwordMatches(password, user)) {
            throw new BadRequestException(WRONG_PASSWORD);
        }
        // Listeners clean up in the same transaction first, e.g. rooms hand ownership to another member.
        events.publishEvent(new AccountDeleting(id));
        users.delete(user);
        rateLimiter.reset(RateLimit.DELETE_ACCOUNT_PER_USER, id.toString());
    }

    private void confirmWithFirebase(User user, String firebaseToken) {
        if (firebaseToken == null || firebaseToken.isBlank()) {
            throw new BadRequestException(SIGN_IN_AGAIN);
        }
        FirebaseTokens.FirebaseIdentity identity;
        try {
            identity = firebase.verify(firebaseToken);
        } catch (UnauthorizedException e) {
            throw new BadRequestException(SIGN_IN_AGAIN);
        }
        if (!identity.uid().equals(user.getFirebaseUid())) {
            throw new BadRequestException(WRONG_LOGIN);
        }
        if (identity.signedInAt().isBefore(clock.instant().minus(FRESH))) {
            throw new BadRequestException(SIGN_IN_AGAIN);
        }
    }

    private boolean passwordMatches(String password, User user) {
        return password != null
                && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72 // BCrypt's limit
                && passwordEncoder.matches(password, user.getPasswordHash());
    }
}
