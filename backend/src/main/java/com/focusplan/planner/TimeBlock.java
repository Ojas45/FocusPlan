package com.focusplan.planner;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String title, Instant startAt, Instant endAt, UUID taskId, Instant now) {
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
}
