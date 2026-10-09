CREATE TABLE products (
    id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    brand VARCHAR(120) NULL,
    category_id UUID NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_products_category
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT
);

CREATE INDEX idx_products_category ON products (category_id);
CREATE INDEX idx_products_name ON products (name);

CREATE TABLE external_catalog_sources (
    code VARCHAR(40) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    license_name VARCHAR(120) NULL,
    license_url TEXT NULL,
    attribution_url TEXT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (code),
    CONSTRAINT ck_external_catalog_sources_code CHECK (code ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);

CREATE TABLE skus (
    id UUID NOT NULL,
    product_id UUID NOT NULL,
    variant VARCHAR(160) NULL,
    package_quantity NUMERIC(18, 6) NULL,
    package_unit_id UUID NULL,
    selling_mode VARCHAR(24) NOT NULL,
    catalog_status VARCHAR(16) NOT NULL,
    external_source_code VARCHAR(40) NULL,
    created_by_user_id UUID NULL,
    image_url TEXT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_skus_selling_mode CHECK (selling_mode IN ('FIXED_PACKAGE', 'WEIGHT', 'VOLUME', 'UNIT')),
    CONSTRAINT ck_skus_catalog_status CHECK (catalog_status IN ('CANONICAL', 'PROVISIONAL')),
    CONSTRAINT ck_skus_package_pair CHECK ((package_quantity IS NULL) = (package_unit_id IS NULL)),
    CONSTRAINT ck_skus_package_quantity_positive CHECK (package_quantity IS NULL OR package_quantity > 0),
    CONSTRAINT ck_skus_fixed_package_has_content CHECK (selling_mode <> 'FIXED_PACKAGE' OR package_quantity IS NOT NULL),
    CONSTRAINT fk_skus_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT fk_skus_package_unit FOREIGN KEY (package_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT,
    CONSTRAINT fk_skus_external_source
        FOREIGN KEY (external_source_code) REFERENCES external_catalog_sources (code) ON DELETE RESTRICT,
    CONSTRAINT fk_skus_created_by_user
        FOREIGN KEY (created_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_skus_single_origin
        CHECK (external_source_code IS NULL OR created_by_user_id IS NULL)
);

CREATE INDEX idx_skus_product_active ON skus (product_id, active);
CREATE INDEX idx_skus_external_source ON skus (external_source_code) WHERE external_source_code IS NOT NULL;
CREATE INDEX idx_skus_created_by_user ON skus (created_by_user_id) WHERE created_by_user_id IS NOT NULL;

CREATE TABLE product_identifiers (
    id UUID NOT NULL,
    sku_id UUID NOT NULL,
    type VARCHAR(16) NOT NULL,
    value VARCHAR(14) NOT NULL,
    normalized_value VARCHAR(14) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_product_identifiers_type CHECK (type IN ('GTIN_8', 'GTIN_12', 'GTIN_13', 'GTIN_14')),
    CONSTRAINT ck_product_identifiers_numeric CHECK (value ~ '^[0-9]+$' AND normalized_value ~ '^[0-9]{14}$'),
    CONSTRAINT ck_product_identifiers_gtin_representation CHECK (
        (type = 'GTIN_8' AND length(value) = 8 AND normalized_value = lpad(value, 14, '0')) OR
        (type = 'GTIN_12' AND length(value) = 12 AND normalized_value = lpad(value, 14, '0')) OR
        (type = 'GTIN_13' AND length(value) = 13 AND normalized_value = lpad(value, 14, '0')) OR
        (type = 'GTIN_14' AND length(value) = 14 AND normalized_value = value)
    ),
    CONSTRAINT uk_product_identifiers_normalized UNIQUE (normalized_value),
    CONSTRAINT fk_product_identifiers_sku FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE RESTRICT
);

CREATE INDEX idx_product_identifiers_sku ON product_identifiers (sku_id);

CREATE TABLE external_catalog_lookups (
    id UUID NOT NULL,
    source_code VARCHAR(40) NOT NULL,
    normalized_gtin VARCHAR(14) NOT NULL,
    result VARCHAR(16) NOT NULL,
    payload JSONB NULL,
    source_modified_at TIMESTAMP(6) WITH TIME ZONE NULL,
    fetched_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    sku_id UUID NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_external_catalog_lookups_source_gtin UNIQUE (source_code, normalized_gtin),
    CONSTRAINT ck_external_catalog_lookups_gtin CHECK (normalized_gtin ~ '^[0-9]{14}$'),
    CONSTRAINT ck_external_catalog_lookups_result CHECK (result IN ('FOUND', 'NOT_FOUND', 'ERROR')),
    CONSTRAINT ck_external_catalog_lookups_found_has_payload
        CHECK (result <> 'FOUND' OR payload IS NOT NULL),
    CONSTRAINT fk_external_catalog_lookups_source
        FOREIGN KEY (source_code) REFERENCES external_catalog_sources (code) ON DELETE RESTRICT,
    CONSTRAINT fk_external_catalog_lookups_sku
        FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE SET NULL
);

CREATE INDEX idx_external_catalog_lookups_gtin ON external_catalog_lookups (normalized_gtin);
CREATE INDEX idx_external_catalog_lookups_sku ON external_catalog_lookups (sku_id) WHERE sku_id IS NOT NULL;

CREATE TABLE comparison_groups (
    id UUID NOT NULL,
    name VARCHAR(160) NOT NULL,
    comparison_unit_id UUID NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_comparison_groups_id_unit UNIQUE (id, comparison_unit_id),
    CONSTRAINT fk_comparison_groups_unit
        FOREIGN KEY (comparison_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE TABLE sku_comparison_measures (
    id UUID NOT NULL,
    sku_id UUID NOT NULL,
    comparison_group_id UUID NOT NULL,
    reference_quantity NUMERIC(18, 6) NOT NULL,
    reference_unit_id UUID NOT NULL,
    comparison_quantity NUMERIC(18, 6) NOT NULL,
    comparison_unit_id UUID NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_sku_comparison_reference_positive CHECK (reference_quantity > 0),
    CONSTRAINT ck_sku_comparison_quantity_positive CHECK (comparison_quantity > 0),
    CONSTRAINT uk_sku_comparison_measure UNIQUE (sku_id, comparison_group_id),
    CONSTRAINT fk_sku_comparison_sku FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sku_comparison_group_unit
        FOREIGN KEY (comparison_group_id, comparison_unit_id)
        REFERENCES comparison_groups (id, comparison_unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_sku_comparison_reference_unit
        FOREIGN KEY (reference_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE INDEX idx_sku_comparison_group ON sku_comparison_measures (comparison_group_id);

CREATE TABLE price_observations (
    id UUID NOT NULL,
    sku_id UUID NOT NULL,
    store_id UUID NULL,
    amount NUMERIC(14, 2) NOT NULL,
    basis_quantity NUMERIC(18, 6) NOT NULL,
    basis_unit_id UUID NOT NULL,
    observed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    source VARCHAR(24) NOT NULL,
    created_by_user_id UUID NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_price_observations_amount_nonnegative CHECK (amount >= 0),
    CONSTRAINT ck_price_observations_basis_positive CHECK (basis_quantity > 0),
    CONSTRAINT ck_price_observations_source CHECK (source IN ('USER_INPUT', 'OCR_CONFIRMED')),
    CONSTRAINT uk_price_observations_id_sku UNIQUE (id, sku_id),
    CONSTRAINT fk_price_observations_sku FOREIGN KEY (sku_id) REFERENCES skus (id) ON DELETE RESTRICT,
    CONSTRAINT fk_price_observations_store FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE RESTRICT,
    CONSTRAINT fk_price_observations_unit FOREIGN KEY (basis_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT,
    CONSTRAINT fk_price_observations_user FOREIGN KEY (created_by_user_id) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX idx_price_observations_sku_observed ON price_observations (sku_id, observed_at DESC);
CREATE INDEX idx_price_observations_user_observed ON price_observations (created_by_user_id, observed_at DESC);

INSERT INTO comparison_groups (id, name, comparison_unit_id, created_at, updated_at) VALUES
    ('30000000-0000-0000-0000-000000000001', 'Price per kilogram', '10000000-0000-0000-0000-000000000002', now(), now()),
    ('30000000-0000-0000-0000-000000000002', 'Price per litre', '10000000-0000-0000-0000-000000000004', now(), now());
