-- The private address that shows a user's plan in their own calendar app. Only a hash is kept.
CREATE TABLE calendar_feeds (
    user_id    UUID        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    token_hash CHAR(64)    NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL
);

-- Calendars a user brought in from Google, Apple or Outlook. The url is private: never return or log it.
CREATE TABLE calendar_imports (
    id             UUID          PRIMARY KEY,
    user_id        UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name           VARCHAR(100)  NOT NULL,
    url            VARCHAR(2000) NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    next_sync_at   TIMESTAMPTZ   NOT NULL,
    last_synced_at TIMESTAMPTZ,
    -- Safe to show. Null when the last sync worked.
    last_error     VARCHAR(300),
    UNIQUE (user_id, url)
);

CREATE INDEX ix_calendar_imports_next_sync ON calendar_imports (next_sync_at);

-- Set on BUSY blocks copied from an imported calendar; every sync replaces them.
ALTER TABLE time_blocks ADD COLUMN calendar_id UUID REFERENCES calendar_imports (id) ON DELETE CASCADE;
CREATE INDEX ix_time_blocks_calendar ON time_blocks (calendar_id) WHERE calendar_id IS NOT NULL;
