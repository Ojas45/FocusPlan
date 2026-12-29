package com.focusplan.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.focusplan.common.error.GlobalExceptionHandler;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.config.AppProperties;
import com.focusplan.config.SecurityConfig;
import com.focusplan.user.UserController;
import com.focusplan.user.UserResponse;
import com.focusplan.user.UserService;
import java.time.Instant;
import java.util.UUID;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** HTTP contract of the auth and user endpoints: validation, status codes, and which routes need a token. */
@WebMvcTest(controllers = {AuthController.class, UserController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, SimpleMeterRegistry.class})
@EnableConfigurationProperties(AppProperties.class)
class AuthWebTest {

    private static final UUID USER_ID = UUID.fromString("7f1c2a52-6a0e-4a39-9d8e-2b1b1f0f6c11");

    @Autowired MockMvc mvc;
    @MockitoBean AuthService authService;
    @MockitoBean UserService userService;
    @MockitoBean JwtDecoder jwtDecoder;
    @MockitoBean com.focusplan.common.ratelimit.RateLimiter rateLimiter;

    @Test
    void signupReturns201WithTheUser() throws Exception {
        when(authService.signup(any())).thenReturn(
                new UserResponse(USER_ID, "ada@example.com", "Asia/Kolkata", Instant.parse("2027-01-01T00:00:00Z"), true, false));

        mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"ada@example.com","password":"correct horse","timezone":"Asia/Kolkata"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(USER_ID.toString()))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void signupValidatesEmailPasswordAndTimezone() throws Exception {
        mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":"short","timezone":"Mars/Base"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'password')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'timezone')]").exists());
    }

    @Test
    void badCredentialsAre401ProblemJson() throws Exception {
        when(authService.login(any())).thenThrow(new UnauthorizedException(AuthService.INVALID_CREDENTIALS));

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"ada@example.com","password":"nope"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(AuthService.INVALID_CREDENTIALS));
    }

    @Test
    void logoutIs204() throws Exception {
        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken":"abc"}"""))
                .andExpect(status().isNoContent());
    }

    @Test
    void meRequiresAToken() throws Exception {
        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void meRejectsAnInvalidToken() throws Exception {
        when(jwtDecoder.decode("garbage")).thenThrow(new BadJwtException("bad"));

        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void meReturnsTheUserFromTheTokenSubject() throws Exception {
        when(userService.getById(USER_ID)).thenReturn(
                new UserResponse(USER_ID, "ada@example.com", "UTC", Instant.parse("2027-01-01T00:00:00Z"), true, false));

        mvc.perform(get("/api/v1/users/me").with(jwt().jwt(j -> j.subject(USER_ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada@example.com"));
    }
}
