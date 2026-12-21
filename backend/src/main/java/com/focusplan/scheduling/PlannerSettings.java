package com.focusplan.scheduling;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "planner_settings")
public class PlannerSettings {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "daily_focus_limit_minutes", nullable = false)
    private int dailyFocusLimitMinutes;

    @Column(name = "work_start", nullable = false)
    private LocalTime workStart;

    @Column(name = "work_end", nullable = false)
    private LocalTime workEnd;

    @Column(name = "weekly_review", nullable = false)
    private boolean weeklyReview;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PlannerSettings() {}

    public PlannerSettings(UUID userId) {
        this.userId = userId;
    }

    public void update(int dailyFocusLimitMinutes, LocalTime workStart, LocalTime workEnd, boolean weeklyReview,
            Instant now) {
        this.dailyFocusLimitMinutes = dailyFocusLimitMinutes;
        this.workStart = workStart;
        this.workEnd = workEnd;
        this.weeklyReview = weeklyReview;
        this.updatedAt = now;
    }

    public UUID getUserId() { return userId; }
    public int getDailyFocusLimitMinutes() { return dailyFocusLimitMinutes; }
    public LocalTime getWorkStart() { return workStart; }
    public LocalTime getWorkEnd() { return workEnd; }
    public boolean isWeeklyReview() { return weeklyReview; }
}
