package com.focusplan.user;

import com.focusplan.common.error.ResourceNotFoundException;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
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
}
