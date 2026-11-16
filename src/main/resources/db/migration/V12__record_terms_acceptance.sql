-- The version of the terms and privacy policy each user accepted, and when. Both are null for an
-- account that never accepted, and the check forbids storing only one of them.
ALTER TABLE users
    ADD COLUMN accepted_terms_version VARCHAR(32) NULL,
    ADD COLUMN accepted_terms_at TIMESTAMP(6) WITH TIME ZONE NULL,
    ADD CONSTRAINT ck_users_accepted_terms_together
        CHECK ((accepted_terms_version IS NULL) = (accepted_terms_at IS NULL));

-- Only test accounts exist when this migration is written, so they are marked as having accepted
-- the first published version instead of being left without an acceptance.
UPDATE users
SET accepted_terms_version = '2026-11-07',
    accepted_terms_at = now();

-- Every sign-up from now on carries the accepted version. Pending sign-ups expire within minutes,
-- so any in flight are dropped rather than given an acceptance they never made.
DELETE FROM pending_registrations;

ALTER TABLE pending_registrations
    ADD COLUMN accepted_terms_version VARCHAR(32) NOT NULL;
