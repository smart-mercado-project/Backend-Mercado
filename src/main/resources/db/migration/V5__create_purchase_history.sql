CREATE TABLE purchases (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    source_session_id UUID NOT NULL,
    store_id UUID NULL,
    completed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'BRL',
    budget_amount NUMERIC(14, 2) NULL,
    total_amount NUMERIC(14, 2) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_purchases_source_session UNIQUE (source_session_id),
    CONSTRAINT uk_purchases_id_user UNIQUE (id, user_id),
    CONSTRAINT ck_purchases_budget_nonnegative CHECK (budget_amount IS NULL OR budget_amount >= 0),
    CONSTRAINT ck_purchases_total_nonnegative CHECK (total_amount >= 0),
    CONSTRAINT fk_purchases_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchases_session_owner
        FOREIGN KEY (source_session_id, user_id)
        REFERENCES shopping_sessions (id, user_id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchases_store FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE RESTRICT
);

CREATE INDEX idx_purchases_user_completed ON purchases (user_id, completed_at DESC);

CREATE TABLE purchase_lines (
    id UUID NOT NULL,
    purchase_id UUID NOT NULL,
    source_cart_item_id UUID NULL,
    sku_id UUID NULL,
    name_snapshot VARCHAR(200) NOT NULL,
    brand_snapshot VARCHAR(120) NULL,
    variant_snapshot VARCHAR(160) NULL,
    category_id_snapshot UUID NULL,
    category_name_snapshot VARCHAR(120) NULL,
    category_path_snapshot TEXT NULL,
    package_quantity_snapshot NUMERIC(18, 6) NULL,
    package_unit_id_snapshot UUID NULL,
    quantity NUMERIC(18, 6) NOT NULL,
    quantity_unit_id UUID NOT NULL,
    price_amount NUMERIC(14, 2) NOT NULL,
    price_basis_quantity NUMERIC(18, 6) NOT NULL,
    price_basis_unit_id UUID NOT NULL,
    line_total_amount NUMERIC(14, 2) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_purchase_lines_source_cart_item UNIQUE (purchase_id, source_cart_item_id),
    CONSTRAINT ck_purchase_lines_quantity_positive CHECK (quantity > 0),
    CONSTRAINT ck_purchase_lines_price_nonnegative CHECK (price_amount >= 0),
    CONSTRAINT ck_purchase_lines_price_basis_positive CHECK (price_basis_quantity > 0),
    CONSTRAINT ck_purchase_lines_total_nonnegative CHECK (line_total_amount >= 0),
    CONSTRAINT ck_purchase_lines_package_pair
        CHECK ((package_quantity_snapshot IS NULL) = (package_unit_id_snapshot IS NULL)),
    CONSTRAINT ck_purchase_lines_package_quantity_positive
        CHECK (package_quantity_snapshot IS NULL OR package_quantity_snapshot > 0),
    CONSTRAINT fk_purchase_lines_purchase FOREIGN KEY (purchase_id) REFERENCES purchases (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_lines_source_cart_item FOREIGN KEY (source_cart_item_id) REFERENCES cart_items (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_lines_sku FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_lines_package_unit FOREIGN KEY (package_unit_id_snapshot) REFERENCES measurement_units (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_lines_quantity_unit FOREIGN KEY (quantity_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_lines_price_unit FOREIGN KEY (price_basis_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE INDEX idx_purchase_lines_purchase ON purchase_lines (purchase_id);
CREATE INDEX idx_purchase_lines_sku ON purchase_lines (sku_id) WHERE sku_id IS NOT NULL;
