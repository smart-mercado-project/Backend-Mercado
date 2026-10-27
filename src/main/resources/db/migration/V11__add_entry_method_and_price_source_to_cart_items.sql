-- How each cart line's identity and price were filled in. Existing lines become MANUAL. The
-- defaults stay so that inserts from a version that does not know these columns keep working.
ALTER TABLE cart_items
    ADD COLUMN entry_method VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN price_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD CONSTRAINT ck_cart_items_entry_method CHECK (entry_method IN
        ('MANUAL', 'BARCODE', 'CATALOG_SEARCH', 'HISTORY', 'SHELF_LABEL', 'PRODUCE_SIGN')),
    ADD CONSTRAINT ck_cart_items_price_source CHECK (price_source IN
        ('MANUAL', 'SHELF_LABEL', 'PRODUCE_SIGN'));
