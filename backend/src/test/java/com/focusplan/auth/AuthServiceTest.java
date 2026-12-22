package com.focusplan.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.auth.AuthDtos.LoginRequest;
import com.focusplan.auth.AuthDtos.SignupRequest;
import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.user.User;
import com.focusplan.user.UserRepository;
import com.focusplan.user.UserResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");

    @Mock UserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AccessTokenService accessTokens;
    @Mock RefreshTokenService refreshTokens;
    @Mock FirebaseTokens firebaseTokens;
    @Mock FirebaseAccounts firebaseAccounts;

    private AuthService service;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode("timing-equalizer-not-a-real-password")).thenReturn("dummy-hash");
        service = new AuthService(users, passwordEncoder, accessTokens, refreshTokens, firebaseTokens, firebaseAccounts,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void signupNormalizesEmailAndStoresOnlyTheHash() {
        when(users.existsByEmail("ada@example.com")).thenReturn(false);
        when(passwordEncoder.encode("correct horse")).thenReturn("bcrypt-hash");
        when(users.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = service.signup(new SignupRequest("  Ada@Example.COM ", "correct horse", "Europe/London"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("ada@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(response.timezone()).isEqualTo("Europe/London");
        assertThat(response.createdAt()).isEqualTo(NOW);
    }

    @Test
    void signupWithTakenEmailIsConflict() {
        when(users.existsByEmail("ada@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.signup(new SignupRequest("ada@example.com", "password1", "UTC")))
                .isInstanceOf(ConflictException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void signupRejectsPasswordsBcryptWouldTruncate() {
        String seventyThreeBytes = "é".repeat(37); // 37 chars, 74 bytes

        assertThatThrownBy(() -> service.signup(new SignupRequest("a@b.com", seventyThreeBytes, "UTC")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void loginReturnsBearerTokensWithFifteenMinuteExpiry() {
        User user = new User("ada@example.com", "bcrypt-hash", "UTC", NOW);
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("correct horse", "bcrypt-hash")).thenReturn(true);
        when(refreshTokens.issue(user))
                .thenReturn(new RefreshTokenService.IssuedRefreshToken("refresh", NOW.plus(Duration.ofDays(7))));
        when(accessTokens.issue(user))
                .thenReturn(new AccessTokenService.AccessToken("access", NOW.plus(Duration.ofMinutes(15))));

        TokenResponse tokens = service.login(new LoginRequest("ADA@example.com", "correct horse"));

        assertThat(tokens.accessToken()).isEqualTo("access");
        assertThat(tokens.tokenType()).isEqualTo("Bearer");
        assertThat(tokens.expiresIn()).isEqualTo(900);
        assertThat(tokens.refreshToken()).isEqualTo("refresh");
        assertThat(tokens.refreshTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    }

    @Test
    void loginWithWrongPasswordIsUnauthorized() {
        User user = new User("ada@example.com", "bcrypt-hash", "UTC", NOW);
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "bcrypt-hash")).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginRequest("ada@example.com", "wrong")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(AuthService.INVALID_CREDENTIALS);
        verify(refreshTokens, never()).issue(any());
    }

    @Test
    void loginWithUnknownEmailStillChecksAPasswordAndGivesTheSameError() {
        when(users.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.matches(anyString(), eq("dummy-hash"))).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginRequest("ghost@example.com", "whatever")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(AuthService.INVALID_CREDENTIALS);
        verify(passwordEncoder).matches("whatever", "dummy-hash");
    }

    @Test
    void refreshReturnsRotatedPair() {
        User user = new User("ada@example.com", "h", "UTC", NOW);
        when(refreshTokens.rotate("old")).thenReturn(new RefreshTokenService.Rotation(user,
                new RefreshTokenService.IssuedRefreshToken("new", NOW.plus(Duration.ofDays(7)))));
        when(accessTokens.issue(user))
                .thenReturn(new AccessTokenService.AccessToken("access2", NOW.plus(Duration.ofMinutes(15))));

        TokenResponse tokens = service.refresh("old");

        assertThat(tokens.refreshToken()).isEqualTo("new");
        assertThat(tokens.accessToken()).isEqualTo("access2");
    }

    @Test
    void logoutRevokesTheRefreshToken() {
        service.logout("token");

        verify(refreshTokens).revoke("token");
    }
}
