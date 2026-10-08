CREATE TABLE shopping_lists (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    name VARCHAR(160) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_used_at TIMESTAMP(6) WITH TIME ZONE NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_shopping_lists_id_user UNIQUE (id, user_id),
    CONSTRAINT fk_shopping_lists_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX idx_shopping_lists_user_updated ON shopping_lists (user_id, updated_at DESC);

CREATE TABLE shopping_list_items (
    id UUID NOT NULL,
    shopping_list_id UUID NOT NULL,
    sku_id UUID NULL,
    name_snapshot VARCHAR(200) NOT NULL,
    brand_snapshot VARCHAR(120) NULL,
    variant_snapshot VARCHAR(160) NULL,
    planned_quantity NUMERIC(18, 6) NULL,
    planned_unit_id UUID NULL,
    position_index INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_shopping_list_items_planned_pair
        CHECK ((planned_quantity IS NULL) = (planned_unit_id IS NULL)),
    CONSTRAINT ck_shopping_list_items_quantity_positive
        CHECK (planned_quantity IS NULL OR planned_quantity > 0),
    CONSTRAINT fk_shopping_list_items_list
        FOREIGN KEY (shopping_list_id) REFERENCES shopping_lists (id) ON DELETE RESTRICT,
    CONSTRAINT fk_shopping_list_items_sku
        FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE RESTRICT,
    CONSTRAINT fk_shopping_list_items_unit
        FOREIGN KEY (planned_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE INDEX idx_shopping_list_items_list_position ON shopping_list_items (shopping_list_id, position_index);

CREATE TABLE shopping_sessions (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL,
    budget_amount NUMERIC(14, 2) NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'BRL',
    shopping_list_id UUID NULL,
    store_id UUID NULL,
    started_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP(6) WITH TIME ZONE NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_shopping_sessions_id_user UNIQUE (id, user_id),
    CONSTRAINT ck_shopping_sessions_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT ck_shopping_sessions_budget_nonnegative
        CHECK (budget_amount IS NULL OR budget_amount >= 0),
    CONSTRAINT ck_shopping_sessions_completion
        CHECK ((status = 'COMPLETED' AND completed_at IS NOT NULL) OR status <> 'COMPLETED'),
    CONSTRAINT fk_shopping_sessions_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_shopping_sessions_list_owner
        FOREIGN KEY (shopping_list_id, user_id)
        REFERENCES shopping_lists (id, user_id) ON DELETE RESTRICT,
    CONSTRAINT fk_shopping_sessions_store
        FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE RESTRICT
);

CREATE INDEX idx_shopping_sessions_user_status_started
    ON shopping_sessions (user_id, status, started_at DESC);
CREATE UNIQUE INDEX uk_shopping_sessions_one_active_per_user
    ON shopping_sessions (user_id) WHERE status = 'ACTIVE';

CREATE TABLE session_list_items (
    id UUID NOT NULL,
    shopping_session_id UUID NOT NULL,
    shopping_list_item_id UUID NULL,
    name_snapshot VARCHAR(200) NOT NULL,
    planned_quantity_snapshot NUMERIC(18, 6) NULL,
    planned_unit_id_snapshot UUID NULL,
    checklist_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_session_list_items_session_id UNIQUE (shopping_session_id, id),
    CONSTRAINT ck_session_list_items_quantity_pair
        CHECK ((planned_quantity_snapshot IS NULL) = (planned_unit_id_snapshot IS NULL)),
    CONSTRAINT ck_session_list_items_quantity_positive
        CHECK (planned_quantity_snapshot IS NULL OR planned_quantity_snapshot > 0),
    CONSTRAINT ck_session_list_items_checklist_status
        CHECK (checklist_status IN ('PENDING', 'CHECKED', 'SKIPPED')),
    CONSTRAINT fk_session_list_items_session
        FOREIGN KEY (shopping_session_id) REFERENCES shopping_sessions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_session_list_items_origin
        FOREIGN KEY (shopping_list_item_id) REFERENCES shopping_list_items (id) ON DELETE SET NULL,
    CONSTRAINT fk_session_list_items_unit
        FOREIGN KEY (planned_unit_id_snapshot) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE INDEX idx_session_list_items_session ON session_list_items (shopping_session_id, created_at);

CREATE TABLE cart_items (
    id UUID NOT NULL,
    shopping_session_id UUID NOT NULL,
    sku_id UUID NULL,
    session_list_item_id UUID NULL,
    price_observation_id UUID NULL,
    name_snapshot VARCHAR(200) NOT NULL,
    brand_snapshot VARCHAR(120) NULL,
    variant_snapshot VARCHAR(160) NULL,
    package_quantity_snapshot NUMERIC(18, 6) NULL,
    package_unit_id_snapshot UUID NULL,
    quantity NUMERIC(18, 6) NOT NULL,
    quantity_unit_id UUID NOT NULL,
    price_amount NUMERIC(14, 2) NOT NULL,
    price_basis_quantity NUMERIC(18, 6) NOT NULL,
    price_basis_unit_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    added_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_cart_items_session_id UNIQUE (shopping_session_id, id),
    CONSTRAINT ck_cart_items_quantity_positive CHECK (quantity > 0),
    CONSTRAINT ck_cart_items_price_nonnegative CHECK (price_amount >= 0),
    CONSTRAINT ck_cart_items_price_basis_positive CHECK (price_basis_quantity > 0),
    CONSTRAINT ck_cart_items_package_pair
        CHECK ((package_quantity_snapshot IS NULL) = (package_unit_id_snapshot IS NULL)),
    CONSTRAINT ck_cart_items_package_quantity_positive
        CHECK (package_quantity_snapshot IS NULL OR package_quantity_snapshot > 0),
    CONSTRAINT ck_cart_items_status CHECK (status IN ('ACTIVE', 'REPLACED', 'REMOVED')),
    CONSTRAINT ck_cart_items_observation_requires_sku
        CHECK (price_observation_id IS NULL OR sku_id IS NOT NULL),
    CONSTRAINT fk_cart_items_session
        FOREIGN KEY (shopping_session_id) REFERENCES shopping_sessions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_items_sku
        FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_items_session_list_same_session
        FOREIGN KEY (shopping_session_id, session_list_item_id)
        REFERENCES session_list_items (shopping_session_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_items_price_observation_same_sku
        FOREIGN KEY (price_observation_id, sku_id)
        REFERENCES price_observations (id, sku_id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_items_quantity_unit
        FOREIGN KEY (quantity_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_items_price_unit
        FOREIGN KEY (price_basis_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_items_package_unit
        FOREIGN KEY (package_unit_id_snapshot) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE INDEX idx_cart_items_session_status_added ON cart_items (shopping_session_id, status, added_at);
CREATE INDEX idx_cart_items_sku ON cart_items (sku_id) WHERE sku_id IS NOT NULL;
CREATE INDEX idx_cart_items_active_session_list_item
    ON cart_items (session_list_item_id)
    WHERE status = 'ACTIVE' AND session_list_item_id IS NOT NULL;

CREATE FUNCTION prevent_active_cart_item_for_skipped_checklist() RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    checklist_state VARCHAR(16);
BEGIN
    IF NEW.status <> 'ACTIVE' OR NEW.session_list_item_id IS NULL THEN
        RETURN NEW;
    END IF;

    SELECT checklist_status
      INTO checklist_state
      FROM session_list_items
     WHERE id = NEW.session_list_item_id
     FOR UPDATE;

    IF checklist_state = 'SKIPPED' THEN
        RAISE EXCEPTION 'An active cart item cannot be linked to a skipped checklist item'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'ck_cart_items_checklist_not_skipped';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_cart_items_prevent_skipped_checklist
BEFORE INSERT OR UPDATE ON cart_items
FOR EACH ROW
EXECUTE FUNCTION prevent_active_cart_item_for_skipped_checklist();

CREATE FUNCTION prevent_skipping_checklist_with_active_cart_items() RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.checklist_status = 'SKIPPED'
       AND EXISTS (
           SELECT 1
             FROM cart_items
            WHERE session_list_item_id = NEW.id
              AND status = 'ACTIVE'
       ) THEN
        RAISE EXCEPTION 'A checklist item with active cart items cannot be skipped'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'ck_session_list_items_skip_without_active_cart_items';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_session_list_items_prevent_skip_with_active_cart_items
BEFORE UPDATE ON session_list_items
FOR EACH ROW
WHEN (OLD.checklist_status IS DISTINCT FROM NEW.checklist_status)
EXECUTE FUNCTION prevent_skipping_checklist_with_active_cart_items();

CREATE TABLE cart_item_substitutions (
    id UUID NOT NULL,
    shopping_session_id UUID NOT NULL,
    source_cart_item_id UUID NOT NULL,
    replacement_cart_item_id UUID NOT NULL,
    original_total_amount NUMERIC(14, 2) NOT NULL,
    replacement_total_amount NUMERIC(14, 2) NOT NULL,
    estimated_savings_amount NUMERIC(14, 2) NOT NULL,
    status VARCHAR(16) NOT NULL,
    applied_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    reverted_at TIMESTAMP(6) WITH TIME ZONE NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_cart_item_substitutions_distinct_items
        CHECK (source_cart_item_id <> replacement_cart_item_id),
    CONSTRAINT ck_cart_item_substitutions_amounts_nonnegative
        CHECK (original_total_amount >= 0 AND replacement_total_amount >= 0 AND estimated_savings_amount >= 0),
    CONSTRAINT ck_cart_item_substitutions_status CHECK (status IN ('APPLIED', 'REVERTED')),
    CONSTRAINT ck_cart_item_substitutions_reverted_at
        CHECK ((status = 'REVERTED' AND reverted_at IS NOT NULL) OR status = 'APPLIED'),
    CONSTRAINT fk_cart_item_substitutions_session
        FOREIGN KEY (shopping_session_id) REFERENCES shopping_sessions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_item_substitutions_source_same_session
        FOREIGN KEY (shopping_session_id, source_cart_item_id)
        REFERENCES cart_items (shopping_session_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_cart_item_substitutions_replacement_same_session
        FOREIGN KEY (shopping_session_id, replacement_cart_item_id)
        REFERENCES cart_items (shopping_session_id, id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uk_cart_item_substitutions_active_source
    ON cart_item_substitutions (source_cart_item_id) WHERE status = 'APPLIED';
CREATE UNIQUE INDEX uk_cart_item_substitutions_active_replacement
    ON cart_item_substitutions (replacement_cart_item_id) WHERE status = 'APPLIED';
CREATE INDEX idx_cart_item_substitutions_session ON cart_item_substitutions (shopping_session_id, applied_at);
