package com.focusplan.planner;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "goals")
public class Goal {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 16)
    private String color;

    @Column(nullable = false)
    private boolean archived;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Goal() {}

    public Goal(UUID userId, String title, String color, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.title = title;
        this.color = color;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String title, String color, boolean archived, Instant now) {
        this.title = title;
        this.color = color;
        this.archived = archived;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getTitle() { return title; }
    public String getColor() { return color; }
    public boolean isArchived() { return archived; }
    public Instant getCreatedAt() { return createdAt; }
}
