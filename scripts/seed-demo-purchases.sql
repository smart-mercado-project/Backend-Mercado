-- Demo seed script (NOT a Flyway migration): populates 15 backdated purchases over the last
-- 6 months for the local development user (default: developer@example.test) so the Smart History
-- spending chart (`GET /api/purchases/spending-series`) and summary (`GET /api/purchases/summary`)
-- have realistic data across DAY (7D), WEEK (30D / 3M), and MONTH (6M / 1Y) views on demo day.
--
-- Usage with Docker Compose:
--   python3 scripts/seed-demo-purchases.py
-- or directly with psql:
--   docker compose exec -T database psql -U backend -d backend_dev < scripts/seed-demo-purchases.sql

\set ON_ERROR_STOP on

DO $$
DECLARE
    v_user_id UUID;
    v_pkg_unit UUID;
    v_kg_unit UUID;
    v_g_unit UUID;
    v_l_unit UUID;
    v_ml_unit UUID;
    v_coffee_cat UUID := '20000000-0000-0000-0000-000000000001';
    v_milk_cat   UUID := '20000000-0000-0000-0000-000000000002';
    v_grains_cat UUID := '20000000-0000-0000-0000-000000000003';
    v_clean_cat  UUID := '20000000-0000-0000-0000-000000000004';
    v_fruit_cat  UUID := '20000000-0000-0000-0000-000000000005';
    v_now        TIMESTAMPTZ := date_trunc('second', now());

    v_days_ago   INT[] := ARRAY[1, 3, 6, 11, 18, 26, 38, 50, 64, 79, 95, 112, 130, 152, 172];
    v_budgets    NUMERIC(14,2)[] := ARRAY[
        120.00, 90.00, 150.00, 110.00, 160.00,
        140.00, 130.00, 100.00, 150.00, 120.00,
        140.00, 110.00, 130.00, 125.00, 115.00
    ];
    v_coffee_prices NUMERIC(14,2)[] := ARRAY[
        16.90, 16.50, 16.20, 15.90, 15.50,
        15.20, 14.90, 14.80, 14.50, 14.40,
        14.20, 14.10, 13.90, 13.80, 13.50
    ];
    v_rice_qty   NUMERIC(18,6)[] := ARRAY[
        2, 1, 3, 2, 3,
        2, 2, 1, 3, 2,
        2, 1, 2, 2, 1
    ];
    v_milk_qty   NUMERIC(18,6)[] := ARRAY[
        4, 2, 6, 3, 5,
        4, 4, 3, 5, 4,
        4, 3, 4, 3, 4
    ];

    i            INT;
    v_session_id UUID;
    v_purchase_id UUID;
    v_line1_id   UUID;
    v_line2_id   UUID;
    v_line3_id   UUID;
    v_completed  TIMESTAMPTZ;
    v_t1         NUMERIC(14,2);
    v_t2         NUMERIC(14,2);
    v_t3         NUMERIC(14,2);
    v_total      NUMERIC(14,2);
BEGIN
    SELECT id INTO v_user_id
      FROM users
     WHERE lower(email) = lower(coalesce(current_setting('mercado.seed_email', true), 'developer@example.test'))
     LIMIT 1;

    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Demo user not found in `users`. Start the API with SEED_ENABLED=true first.';
    END IF;

    SELECT id INTO v_pkg_unit FROM measurement_units WHERE code = 'PACKAGE';
    SELECT id INTO v_kg_unit  FROM measurement_units WHERE code = 'KG';
    SELECT id INTO v_g_unit   FROM measurement_units WHERE code = 'G';
    SELECT id INTO v_l_unit   FROM measurement_units WHERE code = 'L';
    SELECT id INTO v_ml_unit  FROM measurement_units WHERE code = 'ML';

    -- Remove previous runs of this demo script so timestamps stay fresh relative to today.
    DELETE FROM purchase_lines
     WHERE purchase_id IN (
         SELECT id FROM purchases
          WHERE id::text LIKE 'd0000000-0000-0000-0002-0000000000%'
     );
    DELETE FROM purchases
     WHERE id::text LIKE 'd0000000-0000-0000-0002-0000000000%';
    DELETE FROM shopping_sessions
     WHERE id::text LIKE 'd0000000-0000-0000-0001-0000000000%';

    FOR i IN 1..15 LOOP
        v_session_id  := ('d0000000-0000-0000-0001-' || lpad(i::text, 12, '0'))::uuid;
        v_purchase_id := ('d0000000-0000-0000-0002-' || lpad(i::text, 12, '0'))::uuid;
        v_line1_id    := ('d0000000-0000-0000-0011-' || lpad(i::text, 12, '0'))::uuid;
        v_line2_id    := ('d0000000-0000-0000-0012-' || lpad(i::text, 12, '0'))::uuid;
        v_line3_id    := ('d0000000-0000-0000-0013-' || lpad(i::text, 12, '0'))::uuid;

        v_completed := v_now - make_interval(days => v_days_ago[i]);

        v_t1 := round(2 * v_coffee_prices[i], 2);
        v_t2 := round(v_rice_qty[i] * 24.90, 2);
        v_t3 := round(v_milk_qty[i] * 5.49, 2);
        v_total := v_t1 + v_t2 + v_t3;

        INSERT INTO shopping_sessions (
            id, user_id, status, budget_amount, currency,
            started_at, completed_at, created_at, last_activity_at, version
        ) VALUES (
            v_session_id, v_user_id, 'COMPLETED', v_budgets[i], 'BRL',
            v_completed - interval '35 minutes', v_completed, v_completed - interval '35 minutes',
            v_completed, 0
        );

        INSERT INTO purchases (
            id, user_id, source_session_id, completed_at,
            currency, budget_amount, total_amount, created_at
        ) VALUES (
            v_purchase_id, v_user_id, v_session_id, v_completed,
            'BRL', v_budgets[i], v_total, v_completed
        );

        INSERT INTO purchase_lines (
            id, purchase_id, name_snapshot, brand_snapshot,
            category_id_snapshot, category_name_snapshot, category_path_snapshot,
            package_quantity_snapshot, package_unit_id_snapshot,
            quantity, quantity_unit_id, price_amount, price_basis_quantity, price_basis_unit_id,
            line_total_amount
        ) VALUES
        (
            v_line1_id, v_purchase_id, 'Café Torrado e Moído', 'Pilão',
            v_coffee_cat, 'Coffee & Tea', 'Pantry > Coffee & Tea',
            500, v_g_unit,
            2, v_pkg_unit, v_coffee_prices[i], 1, v_pkg_unit,
            v_t1
        ),
        (
            v_line2_id, v_purchase_id, 'Arroz Branco Tipo 1', 'Tio João',
            v_grains_cat, 'Rice, Beans & Grains', 'Pantry > Rice, Beans & Grains',
            5, v_kg_unit,
            v_rice_qty[i], v_pkg_unit, 24.90, 1, v_pkg_unit,
            v_t2
        ),
        (
            v_line3_id, v_purchase_id, 'Leite Integral UHT', 'Itambé',
            v_milk_cat, 'Milk', 'Dairy & Eggs > Milk',
            1, v_l_unit,
            v_milk_qty[i], v_pkg_unit, 5.49, 1, v_pkg_unit,
            v_t3
        );
    END LOOP;
END $$;
