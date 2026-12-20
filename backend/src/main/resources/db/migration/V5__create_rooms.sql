-- Study rooms. Postgres owns who is in which room; live state (presence, timers, leaderboard
-- scores) lives in Redis and can always be rebuilt from here and focus_sessions.
CREATE TABLE rooms (
    id          UUID        PRIMARY KEY,
    name        VARCHAR(80) NOT NULL,
    -- Ownership passes to the longest-standing member when the owner leaves.
    owner_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    invite_code VARCHAR(16) NOT NULL UNIQUE,
    -- The room's week (for leaderboards) runs Monday to Sunday in this zone: the creator's.
    timezone    VARCHAR(64) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);

CREATE TABLE room_members (
    room_id   UUID        NOT NULL REFERENCES rooms (id) ON DELETE CASCADE,
    user_id   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    joined_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (room_id, user_id)
);
CREATE INDEX ix_room_members_user_id ON room_members (user_id);

