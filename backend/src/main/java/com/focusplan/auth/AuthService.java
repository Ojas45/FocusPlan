package com.focusplan.auth;

import com.focusplan.auth.AuthDtos.AuthConfigResponse;
import com.focusplan.auth.AuthDtos.FirebaseLoginRequest;
import com.focusplan.auth.AuthDtos.FirebaseWebConfig;
import com.focusplan.auth.AuthDtos.LoginRequest;
import com.focusplan.auth.AuthDtos.SignupRequest;
import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.ForbiddenException;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.user.EmailNormalizer;
import com.focusplan.user.User;
import com.focusplan.user.UserRepository;
import com.focusplan.user.UserResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    static final String INVALID_CREDENTIALS = "Invalid email or password";
    static final String EMAIL_TAKEN = "An account with this email already exists";
    /** BCrypt only looks at the first 72 bytes of a password. */
    private static final int MAX_PASSWORD_BYTES = 72;

    static final String SIGNUP_CLOSED = "Please sign up on the FocusPlan website. Reload the page and try again.";

    /** Looks exactly like a wrong password to the client; there is just nothing here to guess. */
    static class NoPasswordHereException extends UnauthorizedException {
        NoPasswordHereException() {
            super(INVALID_CREDENTIALS);
        }
    }

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokens;
    private final RefreshTokenService refreshTokens;
    private final FirebaseTokens firebaseTokens;
    private final FirebaseAccounts firebaseAccounts;
    private final Clock clock;
    /** Compared against when the email is unknown, so login takes the same time either way. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, AccessTokenService accessTokens,
                       RefreshTokenService refreshTokens, FirebaseTokens firebaseTokens,
                       FirebaseAccounts firebaseAccounts, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
        this.firebaseTokens = firebaseTokens;
        this.firebaseAccounts = firebaseAccounts;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    public AuthConfigResponse config() {
        return new AuthConfigResponse(firebaseTokens.enabled()
                ? new FirebaseWebConfig(firebaseTokens.projectId(), firebaseTokens.apiKey()) : null);
    }

    public void checkEmailFree(String email) {
        if (users.existsByEmail(EmailNormalizer.normalize(email))) {
            throw new ConflictException(EMAIL_TAKEN);
        }
    }

    public TokenResponse loginWithFirebase(FirebaseLoginRequest request) {
        FirebaseTokens.FirebaseIdentity identity = firebaseTokens.verify(request.idToken());
        User user;
        try {
            user = firebaseAccounts.accountFor(identity, request.timezone());
        } catch (DataIntegrityViolationException e) {
            // Two first sign-ins at once; the other one created the account.
            user = firebaseAccounts.accountFor(identity, request.timezone());
        }
        return tokensFor(user, refreshTokens.issue(user));
    }

    @Transactional
    public UserResponse signup(SignupRequest request) {
        if (firebaseTokens.enabled()) {
            // Otherwise anyone could still register an address that isn't theirs by calling this directly.
            throw new ForbiddenException(SIGNUP_CLOSED);
        }
        if (byteLength(request.password()) > MAX_PASSWORD_BYTES) {
            throw new BadRequestException("Password must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        String email = EmailNormalizer.normalize(request.email());
        if (users.existsByEmail(email)) {
            throw new ConflictException(EMAIL_TAKEN);
        }
        User user = new User(email, passwordEncoder.encode(request.password()), request.timezone(), clock.instant());
        try {
            return UserResponse.from(users.saveAndFlush(user), false);
        } catch (DataIntegrityViolationException e) {
            // Lost a race with a concurrent signup for the same email.
            throw new ConflictException(EMAIL_TAKEN);
        }
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        Optional<User> user = users.findByEmail(EmailNormalizer.normalize(request.email()));
        boolean passwordOk = byteLength(request.password()) <= MAX_PASSWORD_BYTES
                && passwordEncoder.matches(request.password(), user.map(User::getPasswordHash).orElse(dummyHash));
        if (user.isEmpty() || !user.get().hasPassword()) {
            throw new NoPasswordHereException();
        }
        if (!passwordOk) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return tokensFor(user.get(), refreshTokens.issue(user.get()));
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenResponse refresh(String rawRefreshToken) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(rawRefreshToken);
        return tokensFor(rotation.user(), rotation.token());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokens.revoke(rawRefreshToken);
    }

    private TokenResponse tokensFor(User user, RefreshTokenService.IssuedRefreshToken refresh) {
        AccessTokenService.AccessToken access = accessTokens.issue(user);
        long expiresIn = Duration.between(clock.instant(), access.expiresAt()).toSeconds();
        return new TokenResponse(access.value(), "Bearer", expiresIn, refresh.value(), refresh.expiresAt());
    }

    private static int byteLength(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }
}
