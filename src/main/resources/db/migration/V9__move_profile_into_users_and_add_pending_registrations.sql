-- Users carry their own name and default budget; the separate profile table is retired.
ALTER TABLE users
    ADD COLUMN first_name VARCHAR(255) NULL,
    ADD COLUMN last_name VARCHAR(255) NULL,
    ADD COLUMN default_budget_amount NUMERIC(14, 2) NULL,
    ADD COLUMN updated_at TIMESTAMP(6) WITH TIME ZONE NULL,
    ADD CONSTRAINT ck_users_default_budget_nonnegative
        CHECK (default_budget_amount IS NULL OR default_budget_amount >= 0);

-- Keep any existing profile data: the first word of the name is the first name, as in the
-- application, and repeated spaces are collapsed.
UPDATE users u
SET first_name = split_part(p.clean_name, ' ', 1),
    last_name = btrim(substr(p.clean_name, length(split_part(p.clean_name, ' ', 1)) + 1)),
    default_budget_amount = p.default_budget_amount,
    updated_at = p.updated_at
FROM (
    SELECT user_id, regexp_replace(btrim(name), '\s+', ' ', 'g') AS clean_name,
           default_budget_amount, updated_at
    FROM user_profiles
) p
WHERE p.user_id = u.id;

-- Accounts created before names existed get the email local part as first name.
UPDATE users SET first_name = split_part(email, '@', 1) WHERE first_name IS NULL OR first_name = '';
UPDATE users SET last_name = '' WHERE last_name IS NULL;

ALTER TABLE users
    ALTER COLUMN first_name SET NOT NULL,
    ALTER COLUMN last_name SET NOT NULL;

DROP TABLE user_profiles;

-- Sign-ups wait here until the emailed code is confirmed; the account is created afterwards.
CREATE TABLE pending_registrations (
    id UUID NOT NULL,
    first_name VARCHAR(255) NOT NULL,
    last_name VARCHAR(255) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    validation_attempts INTEGER NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_sent_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_pending_registrations_email UNIQUE (email)
);

CREATE INDEX idx_pending_registrations_expires_at ON pending_registrations (expires_at);
