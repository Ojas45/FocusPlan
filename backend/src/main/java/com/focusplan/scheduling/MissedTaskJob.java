package com.focusplan.scheduling;

import com.focusplan.scheduling.SchedulingDtos.ScheduleRequest;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reschedules missed tasks: when an auto-placed block ends and its task is still to do, the user's plan is run
 * again so the task gets new time. Each user's run is its own transaction under an advisory lock, so several
 * instances can run this at once; a second run for the same user finds nothing missed and changes nothing.
 */
@Component
public class MissedTaskJob {

    private static final Logger log = LoggerFactory.getLogger(MissedTaskJob.class);

    private final SchedulingService scheduling;

    public MissedTaskJob(SchedulingService scheduling) {
        this.scheduling = scheduling;
    }

    @Scheduled(cron = "${app.scheduler.missed-cron:0 */15 * * * *}", zone = "UTC")
    public void rescheduleMissed() {
        for (UUID userId : scheduling.usersWithMissedBlocks()) {
            try {
                scheduling.schedule(userId, new ScheduleRequest(null, false));
            } catch (RuntimeException e) {
                log.warn("Rescheduling missed tasks failed for a user", e);
            }
        }
    }
}
