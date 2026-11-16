-- Password recovery uses a six-digit emailed code instead of a link token. One row per user: a new
-- request replaces the previous code, and the row keeps the hourly send counter, so it outlives an
-- expired or exhausted code.
CREATE TABLE password_reset_codes (
    user_id UUID NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    failed_attempts INTEGER NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_sent_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    send_window_started_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    send_count INTEGER NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_password_reset_codes_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_password_reset_codes_failed_attempts CHECK (failed_attempts >= 0),
    CONSTRAINT ck_password_reset_codes_send_count CHECK (send_count >= 1)
);

CREATE INDEX idx_password_reset_codes_expires_at ON password_reset_codes (expires_at);

-- Outstanding link tokens expire within 30 minutes; users request a code instead.
DROP TABLE password_reset_tokens;
