package com.focusplan.events;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes relayed outbox rows and old idempotency records. Set-based, so safe on several instances. */
@Component
public class EventsCleanupJob {

    private final JdbcClient jdbc;
    private final EventsProperties props;
    private final Clock clock;

    public EventsCleanupJob(JdbcClient jdbc, EventsProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.events.cleanup-cron:0 23 3 * * *}", zone = "UTC")
    @Transactional
    public int cleanUp() {
        Instant now = clock.instant();
        int outbox = jdbc.sql("DELETE FROM outbox_events WHERE published_at < :before")
                .param("before", Timestamp.from(now.minus(props.keepPublished()))).update();
        int processed = jdbc.sql("DELETE FROM processed_events WHERE processed_at < :before")
                .param("before", Timestamp.from(now.minus(props.keepProcessed()))).update();
        return outbox + processed;
    }
}
