package com.focusplan.focus;

import java.time.Instant;
import java.util.UUID;

/**
 * Published whenever a focus session starts, pauses, resumes or ends. Listeners that touch anything
 * outside the database (Redis, WebSockets) should run after commit.
 * {@code focusedSeconds} is as of {@code at}.
 */
public record FocusSessionChanged(
        UUID userId,
        UUID sessionId,
        UUID taskId,
        FocusStatus status,
        Integer plannedMinutes,
        Instant startedAt,
        int focusedSeconds,
        Instant at) {

    static FocusSessionChanged of(FocusSession s, Instant now) {
        return new FocusSessionChanged(s.getUserId(), s.getId(), s.getTaskId(), s.getStatus(), s.getPlannedMinutes(),
                s.getStartedAt(), s.focusedSecondsAt(now), now);
    }

    public boolean active() {
        return status == FocusStatus.RUNNING || status == FocusStatus.PAUSED;
    }
}
