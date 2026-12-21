package com.focusplan.ai;

import com.focusplan.common.error.TooManyRequestsException;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Each user's AI requests per local day, counted in Redis ({@code ai-quota:{userId}:{date}}, kept two days), so
 * the limit holds across instances. Scheduled work (the Sunday review) doesn't count.
 */
@Component
public class AiQuota {

    private final StringRedisTemplate redis;
    private final UserService users;
    private final AiProperties properties;
    private final Clock clock;

    public AiQuota(StringRedisTemplate redis, UserService users, AiProperties properties, Clock clock) {
        this.redis = redis;
        this.users = users;
        this.properties = properties;
        this.clock = clock;
    }

    /** Counts one request, or throws 429 (with Retry-After until local midnight) when today's are used up. */
    public void take(UUID userId) {
        ZoneId zone = users.zoneOf(userId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        String key = key(userId, today);
        Long used = redis.opsForValue().increment(key);
        if (used != null && used == 1) {
            redis.expire(key, Duration.ofDays(2));
        }
        if (used != null && used > properties.dailyLimit()) {
            redis.opsForValue().decrement(key);
            Duration untilMidnight = Duration.between(now, today.plusDays(1).atStartOfDay(zone).toInstant());
            throw new TooManyRequestsException("You've used today's " + properties.dailyLimit()
                    + " AI requests. They reset at midnight.", untilMidnight);
        }
    }

    /** Gives back a request that failed on our side or the provider's, so it doesn't cost the user. */
    public void refund(UUID userId) {
        LocalDate today = clock.instant().atZone(users.zoneOf(userId)).toLocalDate();
        redis.opsForValue().decrement(key(userId, today));
    }

    public int remaining(UUID userId) {
        LocalDate today = clock.instant().atZone(users.zoneOf(userId)).toLocalDate();
        String used = redis.opsForValue().get(key(userId, today));
        return Math.max(0, properties.dailyLimit() - (used == null ? 0 : Integer.parseInt(used)));
    }

    static String key(UUID userId, LocalDate day) {
        return "ai-quota:" + userId + ":" + day;
    }
}
