-- What people send with the Feedback button. Goes with the account when it is deleted.
CREATE TABLE feedback (
    id         UUID          PRIMARY KEY,
    user_id    UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind       VARCHAR(20)   NOT NULL CHECK (kind IN ('IDEA', 'PROBLEM', 'OTHER')),
    message    VARCHAR(2000) NOT NULL,
    -- The section it was sent from, e.g. /rooms. Never a full address: those can hold ids and invite codes.
    page       VARCHAR(40),
    created_at TIMESTAMPTZ   NOT NULL
);

CREATE INDEX ix_feedback_created ON feedback (created_at DESC);
CREATE INDEX ix_feedback_user ON feedback (user_id);
