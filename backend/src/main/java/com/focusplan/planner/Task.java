package com.focusplan.planner;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "tasks")
public class Task {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "goal_id")
    private UUID goalId;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(columnDefinition = "text")
    private String notes;

    @Column(name = "planned_date", nullable = false)
    private LocalDate plannedDate;

    @Column(name = "estimated_minutes")
    private Integer estimatedMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TaskStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private TaskPriority priority;

    @Column
    private LocalDate deadline;

    @Column(nullable = false)
    private int position;

    @Column(name = "rolled_over_count", nullable = false)
    private int rolledOverCount;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Task() {}

    public Task(UUID userId, String title, LocalDate plannedDate, int position, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.title = title;
        this.plannedDate = plannedDate;
        this.position = position;
        this.status = TaskStatus.TODO;
        this.priority = TaskPriority.MEDIUM;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void edit(String title, String notes, UUID goalId, Integer estimatedMinutes, Instant now) {
        this.title = title;
        this.notes = notes;
        this.goalId = goalId;
        this.estimatedMinutes = estimatedMinutes;
        this.updatedAt = now;
    }

    public void plan(TaskPriority priority, LocalDate deadline, Instant now) {
        this.priority = priority;
        this.deadline = deadline;
        this.updatedAt = now;
    }

    /** A manual move by the user; unlike the nightly rollover it doesn't count as rolled over. */
    public void moveTo(LocalDate date, int position, Instant now) {
        this.plannedDate = date;
        this.position = position;
        this.updatedAt = now;
    }

    public void reorder(int position, Instant now) {
        this.position = position;
        this.updatedAt = now;
    }

    public void complete(Instant now) {
        this.status = TaskStatus.DONE;
        this.completedAt = now;
        this.updatedAt = now;
    }

    public void skip(Instant now) {
        this.status = TaskStatus.SKIPPED;
        this.completedAt = null;
        this.updatedAt = now;
    }

    public void reopen(Instant now) {
        this.status = TaskStatus.TODO;
        this.completedAt = null;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getGoalId() { return goalId; }
    public String getTitle() { return title; }
    public String getNotes() { return notes; }
    public LocalDate getPlannedDate() { return plannedDate; }
    public Integer getEstimatedMinutes() { return estimatedMinutes; }
    public TaskStatus getStatus() { return status; }
    public TaskPriority getPriority() { return priority; }
    public LocalDate getDeadline() { return deadline; }
    public int getPosition() { return position; }
    public int getRolledOverCount() { return rolledOverCount; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
