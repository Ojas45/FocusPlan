package com.focusplan.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.user.User;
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

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");

    @Mock
    RefreshTokenRepository tokens;

    private final User user = new User("a@b.com", "hash", "UTC", NOW);
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenService(tokens, new AuthProperties(null, null, null, null),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void saveReturnsArgument() {
        when(tokens.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void issueStoresOnlyTheHashAndExpiresInThirtyDays() {
        saveReturnsArgument();

        RefreshTokenService.IssuedRefreshToken issued = service.issue(user);

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getTokenHash())
                .isEqualTo(RefreshTokenService.hash(issued.value()))
                .isNotEqualTo(issued.value())
                .hasSize(64);
        assertThat(issued.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
        assertThat(issued.value()).hasSizeGreaterThanOrEqualTo(43);
    }

    @Test
    void rotateRevokesTheOldTokenAndLinksItToTheNewOne() {
        saveReturnsArgument();
        RefreshToken current = new RefreshToken(user, RefreshTokenService.hash("old"), NOW, NOW.plus(Duration.ofDays(7)));
        when(tokens.findByTokenHashForUpdate(RefreshTokenService.hash("old"))).thenReturn(Optional.of(current));

        RefreshTokenService.Rotation rotation = service.rotate("old");

        assertThat(rotation.user()).isSameAs(user);
        assertThat(rotation.token().value()).isNotEqualTo("old");
        assertThat(current.isRevoked()).isTrue();
        assertThat(current.getReplacedBy()).isNotNull();
    }

    @Test
    void reusingARotatedTokenRevokesEveryTokenOfThatUser() {
        RefreshToken used = new RefreshToken(user, RefreshTokenService.hash("used"), NOW, NOW.plus(Duration.ofDays(7)));
        used.replaceWith(new RefreshToken(user, "next", NOW, NOW.plus(Duration.ofDays(7))), NOW);
        when(tokens.findByTokenHashForUpdate(RefreshTokenService.hash("used"))).thenReturn(Optional.of(used));

        assertThatThrownBy(() -> service.rotate("used")).isInstanceOf(UnauthorizedException.class);
        verify(tokens).revokeAllActiveForUser(user.getId(), NOW);
        verify(tokens, never()).save(any());
    }

    @Test
    void loggedOutTokenIsRejectedWithoutRevokingOtherSessions() {
        RefreshToken loggedOut = new RefreshToken(user, RefreshTokenService.hash("out"), NOW, NOW.plus(Duration.ofDays(7)));
        loggedOut.revoke(NOW);
        when(tokens.findByTokenHashForUpdate(RefreshTokenService.hash("out"))).thenReturn(Optional.of(loggedOut));

        assertThatThrownBy(() -> service.rotate("out")).isInstanceOf(UnauthorizedException.class);
        verify(tokens, never()).revokeAllActiveForUser(any(), any());
    }

    @Test
    void expiredTokenIsRejected() {
        RefreshToken expired = new RefreshToken(user, RefreshTokenService.hash("x"), NOW.minus(Duration.ofDays(8)),
                NOW.minus(Duration.ofDays(1)));
        when(tokens.findByTokenHashForUpdate(RefreshTokenService.hash("x"))).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate("x")).isInstanceOf(UnauthorizedException.class);
        verify(tokens, never()).save(any());
    }

    @Test
    void unknownTokenIsRejected() {
        when(tokens.findByTokenHashForUpdate(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("nope")).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void revokeMarksTokenRevokedAndIgnoresUnknownTokens() {
        RefreshToken token = new RefreshToken(user, RefreshTokenService.hash("t"), NOW, NOW.plus(Duration.ofDays(7)));
        when(tokens.findByTokenHash(RefreshTokenService.hash("t"))).thenReturn(Optional.of(token));
        when(tokens.findByTokenHash(RefreshTokenService.hash("unknown"))).thenReturn(Optional.empty());

        service.revoke("t");
        service.revoke("unknown");

        assertThat(token.getRevokedAt()).isEqualTo(NOW);
    }
}
