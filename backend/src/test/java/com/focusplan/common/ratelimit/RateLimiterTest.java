package com.focusplan.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private static final RateLimit THREE_PER_MINUTE = new RateLimit("test", 3, Duration.ofMinutes(1));

    /** A clock the test can move forward. */
    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2027-03-01T09:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final RateLimiter limiter = new RateLimiter(clock, new io.micrometer.core.instrument.simple.SimpleMeterRegistry(), true);

    @Test
    void allowsUpToTheLimitThenRefusesWithTheTimeLeft() {
        for (int i = 0; i < 3; i++) limiter.consume(THREE_PER_MINUTE, "a");
        clock.now = clock.now.plusSeconds(20);
        assertThatThrownBy(() -> limiter.consume(THREE_PER_MINUTE, "a"))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        e -> assertThat(e.getRetryAfter()).isEqualTo(Duration.ofSeconds(40)));
    }

    @Test
    void keysAreIndependentAndWindowsReset() {
        for (int i = 0; i < 3; i++) limiter.consume(THREE_PER_MINUTE, "a");
        assertThatCode(() -> limiter.consume(THREE_PER_MINUTE, "b")).doesNotThrowAnyException();
        clock.now = clock.now.plusSeconds(60);
        assertThatCode(() -> limiter.consume(THREE_PER_MINUTE, "a")).doesNotThrowAnyException();
    }

    @Test
    void checkDoesNotCountAndResetClears() {
        for (int i = 0; i < 5; i++) limiter.check(THREE_PER_MINUTE, "a");
        for (int i = 0; i < 3; i++) limiter.consume(THREE_PER_MINUTE, "a");
        assertThatThrownBy(() -> limiter.check(THREE_PER_MINUTE, "a")).isInstanceOf(TooManyRequestsException.class);
        limiter.reset(THREE_PER_MINUTE, "a");
        assertThatCode(() -> limiter.check(THREE_PER_MINUTE, "a")).doesNotThrowAnyException();
    }

    @Test
    void oldWindowsAreEvicted() {
        limiter.consume(THREE_PER_MINUTE, "a");
        limiter.consume(THREE_PER_MINUTE, "b");
        clock.now = clock.now.plus(Duration.ofDays(2));
        limiter.evictExpired();
        assertThat(limiter.size()).isZero();
    }

    @Test
    void canBeSwitchedOff() {
        RateLimiter off = new RateLimiter(clock, new io.micrometer.core.instrument.simple.SimpleMeterRegistry(), false);
        for (int i = 0; i < 10; i++) off.consume(THREE_PER_MINUTE, "a");
        assertThat(off.size()).isZero();
    }
}
