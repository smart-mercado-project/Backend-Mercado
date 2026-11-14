-- Produce reference list: species and their varieties, with regional synonyms. It names loose
-- fruits and vegetables in the cart without turning them into catalog SKUs. Rows sharing a species
-- are varieties of it; the row whose slug equals its species is the species itself.
CREATE TABLE produce_items (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    slug VARCHAR(60) NOT NULL,
    name VARCHAR(120) NOT NULL,
    species VARCHAR(60) NOT NULL,
    category_id UUID NOT NULL,
    default_unit_id UUID NOT NULL,
    aliases TEXT[] NOT NULL DEFAULT '{}',
    sort_order INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_produce_items_slug UNIQUE (slug),
    CONSTRAINT ck_produce_items_slug CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT ck_produce_items_species CHECK (species ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT fk_produce_items_category
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT,
    CONSTRAINT fk_produce_items_default_unit
        FOREIGN KEY (default_unit_id) REFERENCES measurement_units (id) ON DELETE RESTRICT
);

CREATE INDEX idx_produce_items_species ON produce_items (species);

-- slug, name, species, category slug, default unit code, aliases (lowercase, accent-free), order
INSERT INTO produce_items (slug, name, species, category_id, default_unit_id, aliases, sort_order)
SELECT seed.slug, seed.name, seed.species, c.id, u.id, seed.aliases, seed.sort_order
FROM (VALUES
    ('tomate', 'Tomate', 'tomate', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 10),
    ('tomate-italiano', 'Tomate italiano', 'tomate', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 11),
    ('tomate-carmem', 'Tomate carmem', 'tomate', 'produce-vegetables', 'KG', ARRAY['tomate salada'], 12),
    ('tomate-cereja', 'Tomate-cereja', 'tomate-cereja', 'produce-vegetables', 'KG', ARRAY['tomate cereja'], 20),
    ('cebola', 'Cebola', 'cebola', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 30),
    ('cebola-branca', 'Cebola branca', 'cebola', 'produce-vegetables', 'KG', ARRAY['cebola amarela'], 31),
    ('cebola-roxa', 'Cebola roxa', 'cebola', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 32),
    ('alho', 'Alho', 'alho', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 40),
    ('batata', 'Batata', 'batata', 'produce-vegetables', 'KG', ARRAY['batata inglesa', 'batatinha'], 50),
    ('batata-doce', 'Batata-doce', 'batata-doce', 'produce-vegetables', 'KG', ARRAY['batata doce'], 60),
    ('cenoura', 'Cenoura', 'cenoura', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 70),
    ('beterraba', 'Beterraba', 'beterraba', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 80),
    ('mandioca', 'Mandioca', 'mandioca', 'produce-vegetables', 'KG', ARRAY['macaxeira', 'aipim'], 90),
    ('chuchu', 'Chuchu', 'chuchu', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 100),
    ('abobrinha', 'Abobrinha', 'abobrinha', 'produce-vegetables', 'KG', ARRAY['abobrinha italiana'], 110),
    ('abobora', 'Abóbora', 'abobora', 'produce-vegetables', 'KG', ARRAY['jerimum'], 120),
    ('abobora-cabotia', 'Abóbora cabotiá', 'abobora', 'produce-vegetables', 'KG', ARRAY['abobora japonesa', 'cabotia', 'kabotia', 'jerimum caboclo'], 121),
    ('abobora-moranga', 'Abóbora moranga', 'abobora', 'produce-vegetables', 'KG', ARRAY['moranga'], 122),
    ('pimentao', 'Pimentão', 'pimentao', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 130),
    ('pimentao-verde', 'Pimentão verde', 'pimentao', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 131),
    ('pimentao-vermelho', 'Pimentão vermelho', 'pimentao', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 132),
    ('pimentao-amarelo', 'Pimentão amarelo', 'pimentao', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 133),
    ('pepino', 'Pepino', 'pepino', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 140),
    ('pepino-japones', 'Pepino japonês', 'pepino', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 141),
    ('quiabo', 'Quiabo', 'quiabo', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 150),
    ('jilo', 'Jiló', 'jilo', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 160),
    ('alface', 'Alface', 'alface', 'produce-vegetables', 'UNIT', ARRAY[]::TEXT[], 170),
    ('alface-crespa', 'Alface crespa', 'alface', 'produce-vegetables', 'UNIT', ARRAY[]::TEXT[], 171),
    ('alface-americana', 'Alface americana', 'alface', 'produce-vegetables', 'UNIT', ARRAY[]::TEXT[], 172),
    ('alface-lisa', 'Alface lisa', 'alface', 'produce-vegetables', 'UNIT', ARRAY[]::TEXT[], 173),
    ('couve', 'Couve', 'couve', 'produce-vegetables', 'UNIT', ARRAY['couve manteiga'], 180),
    ('repolho', 'Repolho', 'repolho', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 190),
    ('repolho-verde', 'Repolho verde', 'repolho', 'produce-vegetables', 'KG', ARRAY['repolho branco'], 191),
    ('repolho-roxo', 'Repolho roxo', 'repolho', 'produce-vegetables', 'KG', ARRAY[]::TEXT[], 192),
    ('brocolis', 'Brócolis', 'brocolis', 'produce-vegetables', 'UNIT', ARRAY['brocolis ninja', 'brocolis americano'], 200),
    ('cheiro-verde', 'Cheiro-verde', 'cheiro-verde', 'produce-vegetables', 'UNIT', ARRAY['cheiro verde', 'salsa e cebolinha', 'tempero verde'], 210),
    ('banana', 'Banana', 'banana', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 300),
    ('banana-prata', 'Banana prata', 'banana', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 301),
    ('banana-nanica', 'Banana nanica', 'banana', 'produce-fruits', 'KG', ARRAY['banana dagua', 'banana caturra'], 302),
    ('banana-maca', 'Banana maçã', 'banana', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 303),
    ('banana-da-terra', 'Banana-da-terra', 'banana', 'produce-fruits', 'KG', ARRAY['banana comprida', 'banana pacova'], 304),
    ('laranja', 'Laranja', 'laranja', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 310),
    ('laranja-pera', 'Laranja pera', 'laranja', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 311),
    ('laranja-lima', 'Laranja lima', 'laranja', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 312),
    ('laranja-bahia', 'Laranja bahia', 'laranja', 'produce-fruits', 'KG', ARRAY['laranja de umbigo'], 313),
    ('tangerina', 'Tangerina', 'tangerina', 'produce-fruits', 'KG', ARRAY['mexerica', 'bergamota', 'mimosa'], 320),
    ('tangerina-ponkan', 'Tangerina ponkan', 'tangerina', 'produce-fruits', 'KG', ARRAY['ponkan', 'mexerica ponkan'], 321),
    ('tangerina-murcote', 'Tangerina murcote', 'tangerina', 'produce-fruits', 'KG', ARRAY['murcote', 'morgote'], 322),
    ('limao', 'Limão', 'limao', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 330),
    ('limao-tahiti', 'Limão tahiti', 'limao', 'produce-fruits', 'KG', ARRAY['limao taiti'], 331),
    ('limao-siciliano', 'Limão siciliano', 'limao', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 332),
    ('maca', 'Maçã', 'maca', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 340),
    ('maca-gala', 'Maçã gala', 'maca', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 341),
    ('maca-fuji', 'Maçã fuji', 'maca', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 342),
    ('mamao', 'Mamão', 'mamao', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 350),
    ('mamao-papaya', 'Mamão papaya', 'mamao', 'produce-fruits', 'KG', ARRAY['papaya', 'mamao havai'], 351),
    ('mamao-formosa', 'Mamão formosa', 'mamao', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 352),
    ('melancia', 'Melancia', 'melancia', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 360),
    ('abacaxi', 'Abacaxi', 'abacaxi', 'produce-fruits', 'UNIT', ARRAY['ananas'], 370),
    ('manga', 'Manga', 'manga', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 380),
    ('manga-tommy', 'Manga tommy', 'manga', 'produce-fruits', 'KG', ARRAY['manga tomi'], 381),
    ('manga-palmer', 'Manga palmer', 'manga', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 382),
    ('manga-espada', 'Manga espada', 'manga', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 383),
    ('uva', 'Uva', 'uva', 'produce-fruits', 'KG', ARRAY[]::TEXT[], 390),
    ('uva-verde', 'Uva verde', 'uva', 'produce-fruits', 'KG', ARRAY['uva italia', 'uva branca'], 391),
    ('uva-roxa', 'Uva roxa', 'uva', 'produce-fruits', 'KG', ARRAY['uva niagara', 'uva preta'], 392)
) AS seed (slug, name, species, category_slug, unit_code, aliases, sort_order)
JOIN categories c ON c.slug = seed.category_slug
JOIN measurement_units u ON u.code = seed.unit_code;

-- A cart line names either a catalog presentation or a produce item, never both.
ALTER TABLE cart_items
    ADD COLUMN produce_item_id UUID NULL,
    ADD CONSTRAINT fk_cart_items_produce_item
        FOREIGN KEY (produce_item_id) REFERENCES produce_items (id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_cart_items_sku_or_produce CHECK (sku_id IS NULL OR produce_item_id IS NULL);

CREATE INDEX idx_cart_items_produce_item ON cart_items (produce_item_id)
    WHERE produce_item_id IS NOT NULL;

-- Produce picked from the list, and produce recognized from a photo (next part).
ALTER TABLE cart_items DROP CONSTRAINT ck_cart_items_entry_method;
ALTER TABLE cart_items ADD CONSTRAINT ck_cart_items_entry_method CHECK (entry_method IN
    ('MANUAL', 'BARCODE', 'CATALOG_SEARCH', 'HISTORY', 'SHELF_LABEL', 'PRODUCE_SIGN',
     'PRODUCE_LIST', 'PRODUCE_CAMERA'));
