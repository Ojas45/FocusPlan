package com.focusplan.auth;

import com.focusplan.common.validation.ValidTimezone;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request and response bodies for {@link AuthController}. */
public final class AuthDtos {

    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @ValidTimezone String timezone) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record SignupCheckRequest(@NotBlank @Email @Size(max = 254) String email) {}

    /** @param idToken Firebase's ID token; {@code timezone} is used if this creates an account */
    public record FirebaseLoginRequest(
            @NotBlank @Size(max = 8192) String idToken,
            @NotBlank @ValidTimezone String timezone) {}

    /** How this server signs people in. {@code firebase} is absent when it isn't set up. */
    public record AuthConfigResponse(FirebaseWebConfig firebase) {}

    /** Public values the browser needs to talk to Firebase. */
    public record FirebaseWebConfig(String projectId, String apiKey) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record TokenResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            String refreshToken,
            Instant refreshTokenExpiresAt) {}
}
