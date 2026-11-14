-- What the on-device produce model suggested and what the shopper confirmed, one row per cart line
-- added from a photo. It measures the model in real use and holds no user, session, cart line or
-- photo; the day, not the instant, keeps a row from being joined back to a cart line by time.
CREATE TABLE capture_events (
    id UUID NOT NULL,
    model_version VARCHAR(40) NOT NULL,
    suggested_label VARCHAR(60) NOT NULL,
    confidence NUMERIC(5, 4) NOT NULL,
    chosen_produce_item_id UUID NULL,
    recorded_on DATE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_capture_events_model_version CHECK (model_version ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT ck_capture_events_suggested_label CHECK (suggested_label ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT ck_capture_events_confidence CHECK (confidence BETWEEN 0 AND 1),
    CONSTRAINT fk_capture_events_chosen_produce_item
        FOREIGN KEY (chosen_produce_item_id) REFERENCES produce_items (id) ON DELETE SET NULL
);

CREATE INDEX idx_capture_events_model_version ON capture_events (model_version, recorded_on);
