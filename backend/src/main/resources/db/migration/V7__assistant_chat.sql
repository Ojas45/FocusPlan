-- Assistant chats: saved conversations the user can come back to or delete.

CREATE TABLE chat_conversations (
    id         UUID         PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- The start of the first message, so the user can tell chats apart.
    title      VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL
);

CREATE INDEX ix_chat_conversations_user ON chat_conversations (user_id, updated_at DESC);

CREATE TABLE chat_messages (
    id              UUID        PRIMARY KEY,
    conversation_id UUID        NOT NULL REFERENCES chat_conversations (id) ON DELETE CASCADE,
    -- Order within the conversation (a user message and its reply share a timestamp).
    seq             BIGINT      GENERATED ALWAYS AS IDENTITY,
    role            VARCHAR(16) NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content         TEXT        NOT NULL,
    -- Changes the assistant suggested, as JSON, each with its status (PROPOSED, APPLIED, DISMISSED).
    actions         TEXT,
    created_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_chat_messages_conversation ON chat_messages (conversation_id, seq);
