CREATE TABLE measurement_dimensions (
    id UUID NOT NULL,
    code VARCHAR(32) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_measurement_dimensions_code UNIQUE (code)
);

CREATE TABLE measurement_units (
    id UUID NOT NULL,
    dimension_id UUID NOT NULL,
    code VARCHAR(32) NOT NULL,
    symbol VARCHAR(16) NOT NULL,
    factor_to_base NUMERIC(24, 12) NOT NULL,
    is_base BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_measurement_units_dimension_code UNIQUE (dimension_id, code),
    CONSTRAINT ck_measurement_units_factor_positive CHECK (factor_to_base > 0),
    CONSTRAINT fk_measurement_units_dimension
        FOREIGN KEY (dimension_id) REFERENCES measurement_dimensions (id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uk_measurement_units_one_base_per_dimension
    ON measurement_units (dimension_id) WHERE is_base;

CREATE TABLE stores (
    id UUID NOT NULL,
    display_name VARCHAR(160) NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE categories (
    id UUID NOT NULL,
    parent_id UUID NULL,
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(140) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_categories_slug UNIQUE (slug),
    CONSTRAINT ck_categories_not_own_parent CHECK (parent_id IS NULL OR parent_id <> id),
    CONSTRAINT fk_categories_parent
        FOREIGN KEY (parent_id) REFERENCES categories (id) ON DELETE RESTRICT
);

CREATE INDEX idx_categories_parent_sort ON categories (parent_id, sort_order, name);

CREATE TABLE category_mappings (
    id UUID NOT NULL,
    taxonomy VARCHAR(16) NOT NULL,
    external_code VARCHAR(64) NOT NULL,
    category_id UUID NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_category_mappings_taxonomy CHECK (taxonomy IN ('GPC', 'NCM')),
    CONSTRAINT fk_category_mappings_category
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uk_category_mappings_active_code
    ON category_mappings (taxonomy, external_code) WHERE active;

INSERT INTO measurement_dimensions (id, code) VALUES
    ('00000000-0000-0000-0000-000000000001', 'MASS'),
    ('00000000-0000-0000-0000-000000000002', 'VOLUME'),
    ('00000000-0000-0000-0000-000000000003', 'LENGTH'),
    ('00000000-0000-0000-0000-000000000004', 'COUNT'),
    ('00000000-0000-0000-0000-000000000005', 'PACKAGE_COUNT'),
    ('00000000-0000-0000-0000-000000000006', 'WASH'),
    ('00000000-0000-0000-0000-000000000007', 'SERVING');

INSERT INTO measurement_units
    (id, dimension_id, code, symbol, factor_to_base, is_base) VALUES
    ('10000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001', 'G', 'g', 1, TRUE),
    ('10000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000001', 'KG', 'kg', 1000, FALSE),
    ('10000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000002', 'ML', 'ml', 1, TRUE),
    ('10000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000002', 'L', 'L', 1000, FALSE),
    ('10000000-0000-0000-0000-000000000005', '00000000-0000-0000-0000-000000000003', 'M', 'm', 1, TRUE),
    ('10000000-0000-0000-0000-000000000006', '00000000-0000-0000-0000-000000000003', 'CM', 'cm', 0.01, FALSE),
    ('10000000-0000-0000-0000-000000000007', '00000000-0000-0000-0000-000000000004', 'UNIT', 'un', 1, TRUE),
    ('10000000-0000-0000-0000-000000000008', '00000000-0000-0000-0000-000000000005', 'PACKAGE', 'pacote', 1, TRUE),
    ('10000000-0000-0000-0000-000000000009', '00000000-0000-0000-0000-000000000006', 'WASH', 'lavagem', 1, TRUE),
    ('10000000-0000-0000-0000-000000000010', '00000000-0000-0000-0000-000000000007', 'SERVING', 'porção', 1, TRUE);
