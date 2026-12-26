-- The Telegram chat a user linked. One chat per user and one user per chat.
CREATE TABLE telegram_links (
    user_id          UUID         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    chat_id          BIGINT       NOT NULL UNIQUE,
    reminders        BOOLEAN      NOT NULL DEFAULT TRUE,
    -- Local time in the user's own time zone.
    reminder_time    TIME         NOT NULL DEFAULT '21:00',
    -- The local day the last check-in went out for, so it goes out once a day.
    last_reminder_on DATE,
    -- A session started from the chat, until the chat is told its planned time is up.
    session_id       UUID         REFERENCES focus_sessions (id) ON DELETE SET NULL,
    linked_at        TIMESTAMPTZ  NOT NULL
);

CREATE INDEX telegram_links_session_idx ON telegram_links (session_id) WHERE session_id IS NOT NULL;

-- One-time codes that prove a chat belongs to a logged-in user. Only the hash is kept; one live code per user.
CREATE TABLE telegram_link_codes (
    user_id    UUID         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    code_hash  CHAR(64)     NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ  NOT NULL
);

-- Telegram resends an update until we answer in time; each is handled once.
CREATE TABLE telegram_updates (
    update_id   BIGINT       PRIMARY KEY,
    received_at TIMESTAMPTZ  NOT NULL
);
