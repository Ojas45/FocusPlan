package com.focusplan.user;

import com.focusplan.common.security.CurrentUserId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public UserResponse me(@CurrentUserId UUID userId) {
        return userService.getById(userId);
    }

    /** {@code password}, or for accounts without one a {@code firebaseToken} from signing in again just now. */
    public record DeleteAccountRequest(@Size(max = 200) String password, @Size(max = 8192) String firebaseToken) {}

    /** Permanently deletes the account and everything in it. Needs the current password, or a fresh Firebase sign-in. */
    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMe(@CurrentUserId UUID userId, @Valid @RequestBody DeleteAccountRequest request) {
        userService.deleteAccount(userId, request.password(), request.firebaseToken());
    }
}
