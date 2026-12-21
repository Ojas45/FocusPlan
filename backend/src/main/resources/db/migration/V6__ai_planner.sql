-- Phase 4: AI planner, auto-scheduler and weekly reviews.

ALTER TABLE tasks
    ADD COLUMN priority VARCHAR(8) NOT NULL DEFAULT 'MEDIUM' CHECK (priority IN ('HIGH', 'MEDIUM', 'LOW')),
    -- The last local day the task should be done by; NULL = no deadline.
    ADD COLUMN deadline DATE;

ALTER TABLE time_blocks
    -- PLAN: time set aside for a task. BUSY: unavailable (meetings, classes). PREFERRED: when you like to focus.
    ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'PLAN' CHECK (kind IN ('PLAN', 'BUSY', 'PREFERRED')),
    -- Placed by the auto-scheduler, which may move it again; a block the user edits stops being auto.
    ADD COLUMN auto BOOLEAN NOT NULL DEFAULT FALSE;

-- The missed-task job looks for auto blocks that have ended.
CREATE INDEX ix_time_blocks_auto_end ON time_blocks (end_at) WHERE auto;

-- One row per user who has changed a setting; missing row = defaults.
CREATE TABLE planner_settings (
    user_id                   UUID     PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    -- Most focus time the auto-scheduler plans into one day.
    daily_focus_limit_minutes INTEGER  NOT NULL CHECK (daily_focus_limit_minutes BETWEEN 30 AND 720),
    -- Local working hours the scheduler fills (PREFERRED blocks may lie outside them).
    work_start                TIME     NOT NULL,
    work_end                  TIME     NOT NULL,
    -- Sunday reviews send aggregated stats to the AI provider, so they are opt-in.
    weekly_review             BOOLEAN  NOT NULL,
    updated_at                TIMESTAMPTZ NOT NULL,
    CHECK (work_end > work_start)
);

CREATE TABLE weekly_reviews (
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- Monday of the reviewed week, in the user's time zone.
    week_start DATE        NOT NULL,
    status     VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    -- The review as JSON (headline, wins, patterns, suggestions); NULL until READY.
    content    TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, week_start)
);
