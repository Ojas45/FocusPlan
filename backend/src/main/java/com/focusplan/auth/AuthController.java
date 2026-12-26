package com.focusplan.auth;

import com.focusplan.auth.AuthDtos.AuthConfigResponse;
import com.focusplan.auth.AuthDtos.FirebaseLoginRequest;
import com.focusplan.auth.AuthDtos.LoginRequest;
import com.focusplan.auth.AuthDtos.RefreshRequest;
import com.focusplan.auth.AuthDtos.SignupCheckRequest;
import com.focusplan.auth.AuthDtos.SignupRequest;
import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.common.error.ApiException;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import com.focusplan.user.EmailNormalizer;
import com.focusplan.user.UserResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RateLimiter rateLimiter;
    private final MeterRegistry metrics;

    public AuthController(AuthService authService, RateLimiter rateLimiter, MeterRegistry metrics) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
        this.metrics = metrics;
        // Start at 0: Prometheus can't see the first increase of a counter that didn't exist before.
        for (String method : List.of("password", "firebase")) {
            for (String result : List.of("success", "failure")) {
                logins(method, result);
            }
        }
    }

    @GetMapping("/config")
    public AuthConfigResponse config() {
        return authService.config();
    }

    /** 409 if the email already has a password account here, so the browser doesn't start a Firebase one for it. */
    @PostMapping("/signup-check")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signupCheck(@Valid @RequestBody SignupCheckRequest request, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.SIGNUP_PER_IP, http.getRemoteAddr());
        authService.checkEmailFree(request.email());
    }

    /** Exchanges a verified Firebase sign-in for our own tokens, creating the account the first time. */
    @PostMapping("/firebase")
    public TokenResponse firebase(@Valid @RequestBody FirebaseLoginRequest request, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.LOGIN_PER_IP, http.getRemoteAddr());
        try {
            TokenResponse tokens = authService.loginWithFirebase(request);
            countLogin("firebase", "success");
            return tokens;
        } catch (ApiException e) {
            countLogin("firebase", "failure");
            throw e;
        }
    }

    /** Only while Firebase is off; with it on, new accounts must prove their email there (403). */
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.SIGNUP_PER_IP, http.getRemoteAddr());
        rateLimiter.consume(RateLimit.SIGNUP_GLOBAL, "all");
        return authService.signup(request);
    }

    /**
     * Limited per IP, and per account on failures only: five wrong passwords lock that email for
     * 15 minutes, whichever IPs they come from. A successful login clears the account's counter. Emails with no password
     * here aren't counted: the browser tries this first, then Firebase, which has limits of its own.
     */
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String email = EmailNormalizer.normalize(request.email());
        rateLimiter.consume(RateLimit.LOGIN_PER_IP, http.getRemoteAddr());
        rateLimiter.check(RateLimit.LOGIN_FAILURES_PER_EMAIL, email);
        try {
            TokenResponse tokens = authService.login(request);
            rateLimiter.reset(RateLimit.LOGIN_FAILURES_PER_EMAIL, email);
            countLogin("password", "success");
            return tokens;
        } catch (AuthService.NoPasswordHereException e) {
            countLogin("password", "failure");
            throw e;
        } catch (UnauthorizedException e) {
            countLogin("password", "failure");
            rateLimiter.consume(RateLimit.LOGIN_FAILURES_PER_EMAIL, email);
            throw e;
        }
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.REFRESH_PER_IP, http.getRemoteAddr());
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.LOGOUT_PER_IP, http.getRemoteAddr());
        authService.logout(request.refreshToken());
    }

    private void countLogin(String method, String result) {
        logins(method, result).increment();
    }

    private Counter logins(String method, String result) {
        return metrics.counter("focusplan.logins", "method", method, "result", result);
    }
}
