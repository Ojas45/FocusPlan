package com.focusplan.focus;

import com.focusplan.common.error.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A timed focus session. All time math happens here, on the server's clock; clients only display it.
 * Focused time = (end or now) - start - time spent paused.
 */
@Entity
@Table(name = "focus_sessions")
public class FocusSession {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "task_id")
    private UUID taskId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private FocusStatus status;

    @Column(name = "planned_minutes")
    private Integer plannedMinutes;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "paused_at")
    private Instant pausedAt;

    @Column(name = "paused_seconds", nullable = false)
    private int pausedSeconds;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "focused_seconds")
    private Integer focusedSeconds;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FocusSession() {}

    public FocusSession(UUID userId, UUID taskId, Integer plannedMinutes, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.taskId = taskId;
        this.plannedMinutes = plannedMinutes;
        this.status = FocusStatus.RUNNING;
        this.startedAt = now;
        this.lastActivityAt = now;
        this.createdAt = now;
    }

    public void pause(Instant now) {
        requireStatus(FocusStatus.RUNNING, "Only a running session can be paused");
        status = FocusStatus.PAUSED;
        pausedAt = now;
        lastActivityAt = now;
    }

    public void resume(Instant now) {
        requireStatus(FocusStatus.PAUSED, "Only a paused session can be resumed");
        foldPause(now);
        status = FocusStatus.RUNNING;
        lastActivityAt = now;
    }

    public void end(Instant now) {
        if (!status.isActive()) {
            throw new ConflictException("This session has already ended");
        }
        foldPause(now);
        endedAt = now;
        focusedSeconds = focusedSecondsAt(now);
        status = FocusStatus.COMPLETED;
        lastActivityAt = now;
    }

    /** Closes a session nobody came back to. Its time isn't counted as focus. */
    public void abandon(Instant now) {
        foldPause(now);
        endedAt = now;
        focusedSeconds = null;
        status = FocusStatus.ABANDONED;
    }

    /** Seconds of actual focus as of {@code now} (excludes pauses). */
    public int focusedSecondsAt(Instant now) {
        if (status == FocusStatus.COMPLETED && focusedSeconds != null) {
            return focusedSeconds;
        }
        Instant end = endedAt != null ? endedAt : now;
        long seconds = wholeSeconds(startedAt, end) - pausedSeconds;
        if (pausedAt != null) {
            seconds -= wholeSeconds(pausedAt, end);
        }
        return (int) Math.max(0, seconds);
    }

    private void foldPause(Instant now) {
        if (pausedAt != null) {
            pausedSeconds += (int) Math.max(0, wholeSeconds(pausedAt, now));
            pausedAt = null;
        }
    }

    /** Rounded, not truncated: a session ended by a timer a few ms short of a minute still counts as one. */
    private static long wholeSeconds(Instant from, Instant to) {
        return Math.round(Duration.between(from, to).toMillis() / 1000.0);
    }

    private void requireStatus(FocusStatus expected, String message) {
        if (status != expected) {
            throw new ConflictException(message);
        }
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getTaskId() { return taskId; }
    public FocusStatus getStatus() { return status; }
    public Integer getPlannedMinutes() { return plannedMinutes; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getPausedAt() { return pausedAt; }
    public Instant getEndedAt() { return endedAt; }
    public Instant getLastActivityAt() { return lastActivityAt; }
}
