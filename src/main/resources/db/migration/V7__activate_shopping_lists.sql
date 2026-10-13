ALTER TABLE shopping_lists ADD COLUMN deleted_at TIMESTAMP(6) WITH TIME ZONE NULL;
CREATE INDEX idx_shopping_lists_user_visible_updated
    ON shopping_lists (user_id, updated_at DESC) WHERE deleted_at IS NULL;

ALTER TABLE shopping_list_items
    ADD COLUMN package_quantity_snapshot NUMERIC(18, 6) NULL,
    ADD COLUMN package_unit_id_snapshot UUID NULL;
ALTER TABLE shopping_list_items
    ADD CONSTRAINT ck_shopping_list_items_package_pair
        CHECK ((package_quantity_snapshot IS NULL) = (package_unit_id_snapshot IS NULL)),
    ADD CONSTRAINT ck_shopping_list_items_package_positive
        CHECK (package_quantity_snapshot IS NULL OR package_quantity_snapshot > 0),
    ADD CONSTRAINT fk_shopping_list_items_package_unit
        FOREIGN KEY (package_unit_id_snapshot) REFERENCES measurement_units (id) ON DELETE RESTRICT;

ALTER TABLE shopping_sessions ADD COLUMN shopping_list_name_snapshot VARCHAR(160) NULL;
UPDATE shopping_sessions s SET shopping_list_name_snapshot = l.name
FROM shopping_lists l WHERE s.shopping_list_id = l.id;

ALTER TABLE session_list_items
    ADD COLUMN sku_id_snapshot UUID NULL,
    ADD COLUMN brand_snapshot VARCHAR(120) NULL,
    ADD COLUMN variant_snapshot VARCHAR(160) NULL,
    ADD COLUMN package_quantity_snapshot NUMERIC(18, 6) NULL,
    ADD COLUMN package_unit_id_snapshot UUID NULL,
    ADD COLUMN position_index_snapshot INTEGER NOT NULL DEFAULT 0;
ALTER TABLE session_list_items
    ADD CONSTRAINT ck_session_list_items_package_pair
        CHECK ((package_quantity_snapshot IS NULL) = (package_unit_id_snapshot IS NULL)),
    ADD CONSTRAINT ck_session_list_items_package_positive
        CHECK (package_quantity_snapshot IS NULL OR package_quantity_snapshot > 0),
    ADD CONSTRAINT fk_session_list_items_sku
        FOREIGN KEY (sku_id_snapshot) REFERENCES skus (id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_session_list_items_package_unit
        FOREIGN KEY (package_unit_id_snapshot) REFERENCES measurement_units (id) ON DELETE RESTRICT;
UPDATE session_list_items si SET
    sku_id_snapshot = li.sku_id,
    brand_snapshot = li.brand_snapshot,
    variant_snapshot = li.variant_snapshot,
    position_index_snapshot = li.position_index
FROM shopping_list_items li WHERE si.shopping_list_item_id = li.id;
CREATE INDEX idx_session_list_items_session_position
    ON session_list_items (shopping_session_id, position_index_snapshot, id);

ALTER TABLE purchase_lines ADD COLUMN session_list_item_id UUID NULL;
UPDATE purchase_lines pl SET session_list_item_id = ci.session_list_item_id
FROM cart_items ci WHERE pl.source_cart_item_id = ci.id;
ALTER TABLE purchase_lines ADD CONSTRAINT fk_purchase_lines_session_list_item
    FOREIGN KEY (session_list_item_id) REFERENCES session_list_items (id) ON DELETE RESTRICT;
CREATE INDEX idx_purchase_lines_session_list_item
    ON purchase_lines (session_list_item_id) WHERE session_list_item_id IS NOT NULL;
