CREATE TABLE goals (
    id         UUID         PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title      VARCHAR(200) NOT NULL,
    color      VARCHAR(16)  NOT NULL,
    archived   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_goals_user_id ON goals (user_id);

CREATE TABLE tasks (
    id                UUID         PRIMARY KEY,
    user_id           UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    goal_id           UUID         REFERENCES goals (id) ON DELETE SET NULL,
    title             VARCHAR(300) NOT NULL,
    notes             TEXT,
    -- The user's local calendar day this task is planned for.
    planned_date      DATE         NOT NULL,
    estimated_minutes INTEGER      CHECK (estimated_minutes BETWEEN 1 AND 1440),
    status            VARCHAR(16)  NOT NULL CHECK (status IN ('TODO', 'DONE', 'SKIPPED')),
    position          INTEGER      NOT NULL DEFAULT 0,
    rolled_over_count INTEGER      NOT NULL DEFAULT 0,
    completed_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_tasks_user_date ON tasks (user_id, planned_date);
-- Rollover scans only unfinished tasks.
CREATE INDEX ix_tasks_todo_date ON tasks (planned_date) WHERE status = 'TODO';

CREATE TABLE time_blocks (
    id         UUID         PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    task_id    UUID         REFERENCES tasks (id) ON DELETE SET NULL,
    title      VARCHAR(200) NOT NULL,
    start_at   TIMESTAMPTZ  NOT NULL,
    end_at     TIMESTAMPTZ  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    CHECK (end_at > start_at)
);
CREATE INDEX ix_time_blocks_user_start ON time_blocks (user_id, start_at);
