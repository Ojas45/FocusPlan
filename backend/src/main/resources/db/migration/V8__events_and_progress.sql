-- Phase 5: domain events (transactional outbox) and the read models their consumers keep up to date.

-- Events are written here in the same transaction as the change they describe, then relayed to Kafka
-- (or straight to the consumers). event_id is the idempotency key every consumer uses.
CREATE TABLE outbox_events (
    id              BIGSERIAL    PRIMARY KEY,
    event_id        UUID         NOT NULL UNIQUE,
    type            VARCHAR(40)  NOT NULL,
    user_id         UUID         NOT NULL,
    payload         JSONB        NOT NULL,
    occurred_at     TIMESTAMPTZ  NOT NULL,
    published_at    TIMESTAMPTZ,
    attempts        INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error      VARCHAR(500)
);

CREATE INDEX outbox_events_pending_idx ON outbox_events (next_attempt_at, id) WHERE published_at IS NULL;
CREATE INDEX outbox_events_published_idx ON outbox_events (published_at) WHERE published_at IS NOT NULL;

-- One row per (consumer, event) handled. Inserted in the same transaction as the consumer's changes,
-- so a redelivered event is recognised and skipped.
CREATE TABLE processed_events (
    consumer     VARCHAR(40)  NOT NULL,
    event_id     UUID         NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);

CREATE INDEX processed_events_processed_at_idx ON processed_events (processed_at);

-- Per user, per local day (the user's time zone when the event happened).
CREATE TABLE user_daily_stats (
    user_id         UUID     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    day             DATE     NOT NULL,
    focus_seconds   INTEGER  NOT NULL DEFAULT 0,
    sessions        INTEGER  NOT NULL DEFAULT 0,
    tasks_completed INTEGER  NOT NULL DEFAULT 0,
    tasks_missed    INTEGER  NOT NULL DEFAULT 0,
    xp              INTEGER  NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, day)
);

-- Every XP grant, keyed by what earned it ("session:<id>", "task:<id>", "day:<date>"), so nothing pays twice
-- even if a task is reopened and completed again.
CREATE TABLE xp_awards (
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source     VARCHAR(80)  NOT NULL,
    amount     INTEGER      NOT NULL CHECK (amount >= 0),
    day        DATE         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, source)
);

-- A snapshot the progress consumer writes after each event: total XP and the streak as of that event.
CREATE TABLE user_progress (
    user_id        UUID         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    xp             INTEGER      NOT NULL DEFAULT 0,
    streak_current INTEGER      NOT NULL DEFAULT 0,
    streak_longest INTEGER      NOT NULL DEFAULT 0,
    freeze_tokens  INTEGER      NOT NULL DEFAULT 0,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE user_badges (
    user_id   UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    badge     VARCHAR(40)  NOT NULL,
    earned_at TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (user_id, badge)
);

CREATE TABLE activity_feed (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    event_id    UUID         NOT NULL,
    kind        VARCHAR(30)  NOT NULL,
    payload     JSONB        NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL,
    UNIQUE (user_id, event_id)
);

CREATE INDEX activity_feed_user_idx ON activity_feed (user_id, id DESC);

-- Backfill from history so existing users start with their real numbers. Days use each user's current zone.
INSERT INTO user_daily_stats (user_id, day, focus_seconds, sessions)
SELECT s.user_id, (s.started_at AT TIME ZONE u.timezone)::date, SUM(s.focused_seconds), COUNT(*)
  FROM focus_sessions s JOIN users u ON u.id = s.user_id
 WHERE s.status = 'COMPLETED'
 GROUP BY 1, 2;

INSERT INTO user_daily_stats AS d (user_id, day, tasks_completed)
SELECT t.user_id, (t.completed_at AT TIME ZONE u.timezone)::date, COUNT(*)
  FROM tasks t JOIN users u ON u.id = t.user_id
 WHERE t.status = 'DONE' AND t.completed_at IS NOT NULL
 GROUP BY 1, 2
ON CONFLICT (user_id, day) DO UPDATE SET tasks_completed = EXCLUDED.tasks_completed;

-- Same XP rules as ProgressRules: 1 XP per focused minute (max 120 a session), 10 per task (15 if high priority),
-- 20 for each day that reached the streak threshold (25 focused minutes).
INSERT INTO xp_awards (user_id, source, amount, day)
SELECT s.user_id, 'session:' || s.id, LEAST(s.focused_seconds / 60, 120), (s.started_at AT TIME ZONE u.timezone)::date
  FROM focus_sessions s JOIN users u ON u.id = s.user_id
 WHERE s.status = 'COMPLETED' AND s.focused_seconds >= 60;

INSERT INTO xp_awards (user_id, source, amount, day)
SELECT t.user_id, 'task:' || t.id, CASE WHEN t.priority = 'HIGH' THEN 15 ELSE 10 END,
       (t.completed_at AT TIME ZONE u.timezone)::date
  FROM tasks t JOIN users u ON u.id = t.user_id
 WHERE t.status = 'DONE' AND t.completed_at IS NOT NULL;

INSERT INTO xp_awards (user_id, source, amount, day)
SELECT user_id, 'day:' || day, 20, day FROM user_daily_stats WHERE focus_seconds >= 1500;

UPDATE user_daily_stats d
   SET xp = x.total
  FROM (SELECT user_id, day, SUM(amount) AS total FROM xp_awards GROUP BY 1, 2) x
 WHERE x.user_id = d.user_id AND x.day = d.day;

-- The streak snapshot is filled in by the progress consumer on each user's next event; reads compute it live.
INSERT INTO user_progress (user_id, xp)
SELECT user_id, SUM(amount) FROM xp_awards GROUP BY user_id;
