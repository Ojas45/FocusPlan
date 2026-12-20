package com.focusplan.user;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, String email, String timezone, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getTimezone(), user.getCreatedAt());
    }
}
