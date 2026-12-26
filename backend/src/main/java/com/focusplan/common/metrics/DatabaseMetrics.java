package com.focusplan.common.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.function.ToDoubleFunction;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Numbers that only the database knows, read when metrics are scraped. Counts only, nothing about a person. */
@Component
public class DatabaseMetrics implements MeterBinder {

    private static final long MAX_AGE_NANOS = 5_000_000_000L;

    private record Counts(long users, long activeSessions, long outboxPending, long outboxParked, long telegramLinks) {}

    private final JdbcClient jdbc;
    private Counts latest;
    private long readAt;

    public DatabaseMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        gauge(registry, "focusplan.users", "Registered users", Counts::users);
        gauge(registry, "focusplan.focus.sessions.active", "Focus sessions running or paused now", Counts::activeSessions);
        gauge(registry, "focusplan.events.pending", "Outbox events waiting to be relayed", Counts::outboxPending);
        gauge(registry, "focusplan.events.parked", "Outbox events given up on", Counts::outboxParked);
        gauge(registry, "focusplan.telegram.links", "Linked Telegram chats", Counts::telegramLinks);
    }

    private void gauge(MeterRegistry registry, String name, String description, ToDoubleFunction<Counts> value) {
        Gauge.builder(name, this, self -> value.applyAsDouble(self.counts())).description(description).register(registry);
    }

    /** One query per scrape, shared by all the gauges. */
    private synchronized Counts counts() {
        if (latest == null || System.nanoTime() - readAt > MAX_AGE_NANOS) {
            latest = jdbc.sql("""
                    SELECT (SELECT COUNT(*) FROM users)                                                AS users,
                           (SELECT COUNT(*) FROM focus_sessions WHERE status IN ('RUNNING', 'PAUSED')) AS active_sessions,
                           (SELECT COUNT(*) FROM outbox_events
                             WHERE published_at IS NULL AND next_attempt_at < '9999-01-01')            AS outbox_pending,
                           (SELECT COUNT(*) FROM outbox_events
                             WHERE published_at IS NULL AND next_attempt_at >= '9999-01-01')           AS outbox_parked,
                           (SELECT COUNT(*) FROM telegram_links)                                       AS telegram_links
                    """).query(Counts.class).single();
            readAt = System.nanoTime();
        }
        return latest;
    }
}
