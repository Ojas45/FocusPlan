package com.focusplan.user;

import java.time.Instant;
import java.util.UUID;

/**
 * @param hasPassword false for accounts that sign in through Firebase
 * @param owner runs this site, and may read the feedback
 */
public record UserResponse(UUID id, String email, String timezone, Instant createdAt, boolean hasPassword,
        boolean owner) {

    public static UserResponse from(User user, boolean owner) {
        return new UserResponse(user.getId(), user.getEmail(), user.getTimezone(), user.getCreatedAt(),
                user.hasPassword(), owner);
    }
}
