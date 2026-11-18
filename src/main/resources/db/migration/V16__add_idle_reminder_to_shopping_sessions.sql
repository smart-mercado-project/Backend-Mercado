ALTER TABLE shopping_sessions ADD COLUMN last_activity_at TIMESTAMP(6) WITH TIME ZONE;

-- Active trips start the idle clock at deploy time, so no old session triggers a burst of reminders.
UPDATE shopping_sessions
SET last_activity_at = CASE WHEN status = 'ACTIVE' THEN now()
                            ELSE COALESCE(completed_at, created_at) END;

ALTER TABLE shopping_sessions ALTER COLUMN last_activity_at SET NOT NULL;

ALTER TABLE shopping_sessions ADD COLUMN idle_reminder_sent_at TIMESTAMP(6) WITH TIME ZONE NULL;

CREATE INDEX idx_shopping_sessions_idle
    ON shopping_sessions (last_activity_at)
    WHERE status = 'ACTIVE' AND idle_reminder_sent_at IS NULL;
