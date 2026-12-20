CREATE TABLE focus_sessions (
    id               UUID        PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    task_id          UUID        REFERENCES tasks (id) ON DELETE SET NULL,
    status           VARCHAR(16) NOT NULL CHECK (status IN ('RUNNING', 'PAUSED', 'COMPLETED', 'ABANDONED')),
    planned_minutes  INTEGER     CHECK (planned_minutes BETWEEN 1 AND 240),
    started_at       TIMESTAMPTZ NOT NULL,
    -- Set only while paused; the time spent paused so far is added to paused_seconds on resume/end.
    paused_at        TIMESTAMPTZ,
    paused_seconds   INTEGER     NOT NULL DEFAULT 0,
    ended_at         TIMESTAMPTZ,
    -- Computed by the server when a session is completed; abandoned sessions don't count.
    focused_seconds  INTEGER,
    last_activity_at TIMESTAMPTZ NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    CHECK ((status = 'PAUSED') = (paused_at IS NOT NULL))
);

-- At most one session in progress (running or paused) per user, even under concurrent requests.
CREATE UNIQUE INDEX ux_focus_sessions_one_active ON focus_sessions (user_id) WHERE status IN ('RUNNING', 'PAUSED');
CREATE INDEX ix_focus_sessions_user_started ON focus_sessions (user_id, started_at);
CREATE INDEX ix_focus_sessions_active_activity ON focus_sessions (last_activity_at) WHERE status IN ('RUNNING', 'PAUSED');
