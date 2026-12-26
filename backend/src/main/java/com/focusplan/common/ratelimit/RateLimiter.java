package com.focusplan.common.ratelimit;

import com.focusplan.common.error.TooManyRequestsException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fixed-window counters kept in memory. Enough for a single API instance; with several instances each
 * one counts on its own (limits become per instance), and a shared store such as Redis would be needed.
 */
@Component
public class RateLimiter {

    static final String MESSAGE = "Too many attempts. Please wait a few minutes and try again.";
    /** Bounds memory if someone sprays many distinct keys; past this, expired windows are dropped first. */
    static final int MAX_KEYS = 100_000;

    private record Window(Instant start, int count) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private final MeterRegistry metrics;
    private final boolean enabled;

    public RateLimiter(Clock clock, MeterRegistry metrics, @Value("${app.rate-limit.enabled:true}") boolean enabled) {
        this.clock = clock;
        this.metrics = metrics;
        this.enabled = enabled;
    }

    /** Counts one event; throws 429 if this event goes over the limit. */
    public void consume(RateLimit limit, String key) {
        if (!enabled) return;
        Instant now = clock.instant();
        Window w = windows.compute(id(limit, key), (k, old) ->
                old == null || expired(old, limit, now) ? new Window(now, 1) : new Window(old.start(), old.count() + 1));
        if (w.count() > limit.max()) {
            throw tooMany(w, limit, now);
        }
        if (windows.size() > MAX_KEYS) {
            evictExpired();
        }
    }

    /** Throws 429 if the limit is already used up, without counting an event. */
    public void check(RateLimit limit, String key) {
        if (!enabled) return;
        Instant now = clock.instant();
        Window w = windows.get(id(limit, key));
        if (w != null && !expired(w, limit, now) && w.count() >= limit.max()) {
            throw tooMany(w, limit, now);
        }
    }

    public void reset(RateLimit limit, String key) {
        windows.remove(id(limit, key));
    }

    @Scheduled(fixedDelayString = "PT5M")
    public void evictExpired() {
        Instant now = clock.instant();
        // Every window is at most a day long, so anything older can go regardless of its limit.
        windows.values().removeIf(w -> w.start().isBefore(now.minus(Duration.ofDays(1))));
        if (windows.size() > MAX_KEYS) {
            windows.clear();
        }
    }

    int size() {
        return windows.size();
    }

    private static String id(RateLimit limit, String key) {
        return limit.name() + ':' + key;
    }

    private static boolean expired(Window w, RateLimit limit, Instant now) {
        return !now.isBefore(w.start().plus(limit.window()));
    }

    private TooManyRequestsException tooMany(Window w, RateLimit limit, Instant now) {
        metrics.counter("focusplan.rate.limited", "limit", limit.name()).increment();
        Duration wait = Duration.between(now, w.start().plus(limit.window()));
        return new TooManyRequestsException(MESSAGE, wait.isNegative() ? Duration.ZERO : wait);
    }
}
