package com.focusplan.progress;

import com.focusplan.events.DomainEvent;
import com.focusplan.events.EventConsumer;
import java.sql.Timestamp;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Writes one activity-feed entry per event. The (user, event) unique key makes a replay a no-op. */
@Component
public class FeedConsumer implements EventConsumer {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public FeedConsumer(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public String name() {
        return "feed";
    }

    @Override
    public void handle(DomainEvent event) {
        // Inserts nothing if the account has been deleted since.
        jdbc.sql("""
                INSERT INTO activity_feed (user_id, event_id, kind, payload, occurred_at)
                SELECT :userId, :eventId, :kind, CAST(:payload AS jsonb), :at
                 WHERE EXISTS (SELECT 1 FROM users WHERE id = :userId)
                ON CONFLICT (user_id, event_id) DO NOTHING
                """)
                .param("userId", event.userId())
                .param("eventId", event.eventId())
                .param("kind", event.type().name())
                .param("payload", mapper.writeValueAsString(event.payload()))
                .param("at", Timestamp.from(event.occurredAt()))
                .update();
    }
}
