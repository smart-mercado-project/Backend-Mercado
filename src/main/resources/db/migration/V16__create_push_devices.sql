CREATE TABLE push_devices (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    token VARCHAR(512) NOT NULL,
    platform VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_seen_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_push_devices_token UNIQUE (token),
    CONSTRAINT fk_push_devices_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_push_devices_user ON push_devices (user_id);
