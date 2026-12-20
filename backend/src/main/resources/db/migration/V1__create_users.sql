CREATE TABLE users (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    timezone      VARCHAR(64)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL
);

-- Emails are stored lower-cased by the application; the index enforces uniqueness regardless.
CREATE UNIQUE INDEX ux_users_email ON users (LOWER(email));
