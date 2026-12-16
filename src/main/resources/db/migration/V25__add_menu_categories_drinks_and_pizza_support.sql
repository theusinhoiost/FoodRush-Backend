-- =========================================================================
-- V25: MENU CATEGORIES (DRINKS, SIDES, DESSERTS, COMBOS) & BUILDABLE PIZZAS
-- Adds category, alcoholic flag, pizza_pricing_rule on menu_items;
-- max_flavors & slices on menu_item_sizes; group_type on complement_groups.
-- Also enriches seeded restaurants with realistic drinks and a buildable pizza.
-- =========================================================================

ALTER TABLE menu_items
    ADD COLUMN IF NOT EXISTS category VARCHAR(20) NOT NULL DEFAULT 'MAIN',
    ADD COLUMN IF NOT EXISTS pizza_pricing_rule VARCHAR(20) NOT NULL DEFAULT 'HIGHEST_PRICE',
    ADD COLUMN IF NOT EXISTS alcoholic BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE menu_item_sizes
    ADD COLUMN IF NOT EXISTS max_flavors INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS slices INT;

ALTER TABLE complement_groups
    ADD COLUMN IF NOT EXISTS group_type VARCHAR(20) NOT NULL DEFAULT 'STANDARD';

CREATE INDEX IF NOT EXISTS idx_menu_items_restaurant_category
    ON menu_items (restaurant_id, category, available);

-- Categorize existing seeded side & pizza items
UPDATE menu_items
SET category = 'SIDE'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc2';

UPDATE menu_items
SET category = 'PIZZA',
    pizza_pricing_rule = 'HIGHEST_PRICE'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc3';

UPDATE menu_item_sizes
SET max_flavors = 2,
    slices = 8
WHERE id = 'dddddddd-dddd-dddd-dddd-ddddddddddd5';

-- Seed buildable pizza flavors & crust groups for Pizza Margherita Clássica
INSERT INTO complement_groups (id, menu_item_id, name, required, min_quantity, max_quantity, group_type)
VALUES
    ('eeeeeeee-0000-0000-0000-000000000010', 'cccccccc-cccc-cccc-cccc-ccccccccccc3', 'Sabores da Pizza', TRUE, 1, 2, 'FLAVOR'),
    ('eeeeeeee-0000-0000-0000-000000000011', 'cccccccc-cccc-cccc-cccc-ccccccccccc3', 'Borda Recheada', FALSE, 0, 1, 'CRUST')
ON CONFLICT (id) DO NOTHING;

INSERT INTO complement_items (id, group_id, name, price, available)
VALUES
    ('ffffffff-0000-0000-0000-000000000010', 'eeeeeeee-0000-0000-0000-000000000010', 'Margherita Clássica', 54.90, TRUE),
    ('ffffffff-0000-0000-0000-000000000011', 'eeeeeeee-0000-0000-0000-000000000010', 'Calabresa Artesanal', 58.90, TRUE),
    ('ffffffff-0000-0000-0000-000000000012', 'eeeeeeee-0000-0000-0000-000000000010', 'Portuguesa Tradicional', 62.90, TRUE),
    ('ffffffff-0000-0000-0000-000000000013', 'eeeeeeee-0000-0000-0000-000000000010', 'Quatro Queijos Especial', 68.90, TRUE),
    ('ffffffff-0000-0000-0000-000000000014', 'eeeeeeee-0000-0000-0000-000000000011', 'Borda Tradicional', 0.00, TRUE),
    ('ffffffff-0000-0000-0000-000000000015', 'eeeeeeee-0000-0000-0000-000000000011', 'Borda de Catupiry', 12.00, TRUE),
    ('ffffffff-0000-0000-0000-000000000016', 'eeeeeeee-0000-0000-0000-000000000011', 'Borda de Cheddar', 12.00, TRUE)
ON CONFLICT (id) DO NOTHING;

-- Seed drinks for both restaurants (enables Drinks section & Cart upsell out-of-the-box)
INSERT INTO menu_items (id, restaurant_id, name, description, base_price, available, category, alcoholic)
VALUES
    ('cccccccc-cccc-cccc-cccc-ccccccccccc8', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1', 'Coca-Cola Original', 'Refrigerante bem gelado para acompanhar seu burger', 6.90, TRUE, 'DRINK', FALSE),
    ('cccccccc-cccc-cccc-cccc-ccccccccccc9', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2', 'Guaraná Antarctica', 'Refrigerante clássico perfeito para pizza em família', 13.90, TRUE, 'DRINK', FALSE)
ON CONFLICT (id) DO NOTHING;

INSERT INTO menu_item_sizes (id, menu_item_id, name, price, stock_quantity, initial_stock, low_stock_alert_percent, version, available, max_flavors)
VALUES
    ('dddddddd-dddd-dddd-dddd-ddddddddddd8', 'cccccccc-cccc-cccc-cccc-ccccccccccc8', 'Lata 350ml', 6.90, 60, 60, 20, 0, TRUE, 1),
    ('dddddddd-dddd-dddd-dddd-ddddddddddd9', 'cccccccc-cccc-cccc-cccc-ccccccccccc9', 'Garrafa 2L', 13.90, 35, 35, 20, 0, TRUE, 1)
ON CONFLICT (id) DO NOTHING;
