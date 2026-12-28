-- A replacement token that was itself replaced because its reply never reached the browser. Nobody should hold it,
-- so presenting it means the session leaked.
ALTER TABLE refresh_tokens ADD COLUMN superseded BOOLEAN NOT NULL DEFAULT FALSE;
