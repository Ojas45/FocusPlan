package com.focusplan.user;

import java.time.Instant;
import java.util.UUID;

/** @param hasPassword false for accounts that sign in through Firebase */
public record UserResponse(UUID id, String email, String timezone, Instant createdAt, boolean hasPassword) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getTimezone(), user.getCreatedAt(),
                user.hasPassword());
    }
}
