package com.focusplan.focus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;

public final class FocusDtos {

    private FocusDtos() {}

    public record StartSessionRequest(UUID taskId, @Min(1) @Max(240) Integer plannedMinutes) {}

    /**
     * {@code focusedSeconds} is as of {@code serverTime}. While RUNNING, clients add the time since they
     * received the response to keep a ticking display without trusting their own clock for the total.
     */
    public record SessionResponse(
            UUID id,
            UUID taskId,
            FocusStatus status,
            Integer plannedMinutes,
            Instant startedAt,
            Instant endedAt,
            int focusedSeconds,
            Instant serverTime) {

        static SessionResponse from(FocusSession s, Instant now) {
            return new SessionResponse(s.getId(), s.getTaskId(), s.getStatus(), s.getPlannedMinutes(),
                    s.getStartedAt(), s.getEndedAt(), s.focusedSecondsAt(now), now);
        }
    }
}
