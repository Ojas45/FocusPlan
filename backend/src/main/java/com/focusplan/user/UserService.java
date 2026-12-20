package com.focusplan.user;

import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    static final String WRONG_PASSWORD = "That password isn't right";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder, RateLimiter rateLimiter) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
    }

    @Transactional(readOnly = true)
    public UserResponse getById(UUID id) {
        return users.findById(id)
                .map(UserResponse::from)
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
     * focus sessions, so nothing of theirs is left behind. A wrong password is a 400, not a 401, so the
     * client doesn't mistake it for an expired session.
     */
    @Transactional
    public void deleteAccount(UUID id, String password) {
        rateLimiter.consume(RateLimit.DELETE_ACCOUNT_PER_USER, id.toString());
        User user = users.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        boolean tooLong = password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72; // BCrypt's limit
        if (tooLong || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BadRequestException(WRONG_PASSWORD);
        }
        users.delete(user);
        rateLimiter.reset(RateLimit.DELETE_ACCOUNT_PER_USER, id.toString());
    }
}
