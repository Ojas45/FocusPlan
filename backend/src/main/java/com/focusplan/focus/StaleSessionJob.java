package com.focusplan.focus;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Abandons sessions left running (or paused) with no activity for {@code app.focus.stale-after},
 * e.g. the tab was closed mid-session. This also frees the user to start a new one.
 */
@Component
public class StaleSessionJob {

    private static final Logger log = LoggerFactory.getLogger(StaleSessionJob.class);

    private final FocusSessionRepository sessions;
    private final FocusProperties props;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public StaleSessionJob(FocusSessionRepository sessions, FocusProperties props, Clock clock,
            ApplicationEventPublisher events) {
        this.sessions = sessions;
        this.props = props;
        this.clock = clock;
        this.events = events;
    }

    @Scheduled(cron = "${app.focus.stale-check-cron:0 */5 * * * *}", zone = "UTC")
    @Transactional
    public int abandonStaleSessions() {
        Instant now = clock.instant();
        List<FocusSession> stale = sessions.findStale(now.minus(props.staleAfter()));
        stale.forEach(s -> {
            s.abandon(now);
            events.publishEvent(FocusSessionChanged.of(s, now));
        });
        if (!stale.isEmpty()) {
            log.info("Abandoned {} stale focus session(s)", stale.size());
        }
        return stale.size();
    }
}
