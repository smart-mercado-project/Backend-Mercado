CREATE TABLE users (
    id UUID NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE user_profiles (
    user_id UUID NOT NULL,
    name VARCHAR(160) NOT NULL,
    default_budget_amount NUMERIC(14, 2) NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT ck_user_profiles_default_budget_nonnegative
        CHECK (default_budget_amount IS NULL OR default_budget_amount >= 0),
    CONSTRAINT fk_user_profiles_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE auth_sessions (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP(6) WITH TIME ZONE NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_auth_sessions_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_auth_sessions_user ON auth_sessions (user_id);
CREATE INDEX idx_auth_sessions_expiration ON auth_sessions (expires_at);

CREATE TABLE auth_refresh_tokens (
    id UUID NOT NULL,
    session_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    consumed_at TIMESTAMP(6) WITH TIME ZONE NULL,
    replaced_by_id UUID NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_auth_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_auth_refresh_tokens_session
        FOREIGN KEY (session_id) REFERENCES auth_sessions (id) ON DELETE CASCADE
);

ALTER TABLE auth_refresh_tokens
    ADD CONSTRAINT fk_auth_refresh_tokens_replacement
    FOREIGN KEY (replaced_by_id) REFERENCES auth_refresh_tokens (id) ON DELETE SET NULL;

CREATE INDEX idx_auth_refresh_tokens_session ON auth_refresh_tokens (session_id);
CREATE INDEX idx_auth_refresh_tokens_replacement ON auth_refresh_tokens (replaced_by_id);
