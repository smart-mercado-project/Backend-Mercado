-- Prices compare per unit, per metre and per wash too, not only per kilogram and litre
-- (ComparisonBasis). Packages and servings still have no basis: neither says what is inside.
INSERT INTO comparison_groups (id, name, comparison_unit_id, created_at, updated_at) VALUES
    ('30000000-0000-0000-0000-000000000003', 'Price per unit', '10000000-0000-0000-0000-000000000007', now(), now()),
    ('30000000-0000-0000-0000-000000000004', 'Price per metre', '10000000-0000-0000-0000-000000000005', now(), now()),
    ('30000000-0000-0000-0000-000000000005', 'Price per wash', '10000000-0000-0000-0000-000000000009', now(), now());
