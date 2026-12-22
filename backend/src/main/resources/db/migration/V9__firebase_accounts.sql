-- People who sign in through Firebase (Google, or a password Firebase keeps) have no password here.
ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;
-- Firebase's stable id for the person; their email can change, this doesn't.
ALTER TABLE users ADD COLUMN firebase_uid VARCHAR(128);
CREATE UNIQUE INDEX ux_users_firebase_uid ON users (firebase_uid);
-- There is always at least one way in.
ALTER TABLE users ADD CONSTRAINT ck_users_can_sign_in CHECK (password_hash IS NOT NULL OR firebase_uid IS NOT NULL);
