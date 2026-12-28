package com.focusplan.planner;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A span of time on the calendar, optionally reserved for a task. */
@Entity
@Table(name = "time_blocks")
public class TimeBlock {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "task_id")
    private UUID taskId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BlockKind kind;

    /** Placed by the auto-scheduler, which may move it again. */
    @Column(nullable = false)
    private boolean auto;

    /** The imported calendar this was copied from; such blocks are only changed by a sync. */
    @Column(name = "calendar_id", insertable = false, updatable = false)
    private UUID calendarId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TimeBlock() {}

    public TimeBlock(UUID userId, String title, Instant startAt, Instant endAt, UUID taskId, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.title = title;
        this.startAt = startAt;
        this.endAt = endAt;
        this.taskId = taskId;
        this.kind = BlockKind.PLAN;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** A block placed by the auto-scheduler. */
    public static TimeBlock scheduled(UUID userId, String title, Instant startAt, Instant endAt, UUID taskId, Instant now) {
        TimeBlock block = new TimeBlock(userId, title, startAt, endAt, taskId, now);
        block.auto = true;
        return block;
    }

    public void setKind(BlockKind kind) {
        this.kind = kind;
    }

    /** An edit by the user: the block is theirs now, and the scheduler leaves it alone. */
    public void update(String title, Instant startAt, Instant endAt, UUID taskId, Instant now) {
        this.auto = false;
        this.title = title;
        this.startAt = startAt;
        this.endAt = endAt;
        this.taskId = taskId;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getTaskId() { return taskId; }
    public String getTitle() { return title; }
    public Instant getStartAt() { return startAt; }
    public Instant getEndAt() { return endAt; }
    public BlockKind getKind() { return kind; }
    public UUID getCalendarId() { return calendarId; }
    public boolean isAuto() { return auto; }
}
