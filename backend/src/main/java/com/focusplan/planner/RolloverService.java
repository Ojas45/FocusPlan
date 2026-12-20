package com.focusplan.planner;

import com.focusplan.user.UserRepository;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rolls unfinished tasks over to the user's new day once midnight passes in their time zone.
 * Runs every 15 minutes (time zones differ by 15-minute steps), one set-based UPDATE per time zone.
 * Safe to run any number of times and from several app instances at once.
 */
@Service
public class RolloverService {

    private static final Logger log = LoggerFactory.getLogger(RolloverService.class);

    private final UserRepository users;
    private final TaskRepository tasks;
    private final Clock clock;

    public RolloverService(UserRepository users, TaskRepository tasks, Clock clock) {
        this.users = users;
        this.tasks = tasks;
        this.clock = clock;
    }

    /**
     * Transactional itself: it calls {@link #rollOverAll()} on {@code this}, which bypasses the proxy, so
     * that method's own {@code @Transactional} doesn't apply here.
     */
    @Scheduled(cron = "${app.planner.rollover-cron:0 */15 * * * *}", zone = "UTC")
    @Transactional
    public void scheduledRollover() {
        int moved = rollOverAll();
        if (moved > 0) {
            log.info("Rolled over {} unfinished task(s)", moved);
        }
    }

    @Transactional
    public int rollOverAll() {
        Instant now = clock.instant();
        int moved = 0;
        for (String timezone : users.findDistinctTimezones()) {
            try {
                LocalDate today = now.atZone(ZoneId.of(timezone)).toLocalDate();
                moved += tasks.rollOver(timezone, today, now);
            } catch (DateTimeException e) {
                log.warn("Skipping rollover for unknown time zone '{}'", timezone);
            }
        }
        return moved;
    }
}
