package com.focusplan.auth;

import com.focusplan.auth.AuthDtos.LoginRequest;
import com.focusplan.auth.AuthDtos.RefreshRequest;
import com.focusplan.auth.AuthDtos.SignupRequest;
import com.focusplan.auth.AuthDtos.TokenResponse;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import com.focusplan.user.EmailNormalizer;
import com.focusplan.user.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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

    public AuthController(AuthService authService, RateLimiter rateLimiter) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.SIGNUP_PER_IP, http.getRemoteAddr());
        rateLimiter.consume(RateLimit.SIGNUP_GLOBAL, "all");
        return authService.signup(request);
    }

    /**
     * Limited per IP, and per account on failures only: five wrong passwords lock that email for
     * 15 minutes, whichever IPs they come from. A successful login clears the account's counter.
     */
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String email = EmailNormalizer.normalize(request.email());
        rateLimiter.consume(RateLimit.LOGIN_PER_IP, http.getRemoteAddr());
        rateLimiter.check(RateLimit.LOGIN_FAILURES_PER_EMAIL, email);
        try {
            TokenResponse tokens = authService.login(request);
            rateLimiter.reset(RateLimit.LOGIN_FAILURES_PER_EMAIL, email);
            return tokens;
        } catch (UnauthorizedException e) {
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
    public void logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
    }
}
