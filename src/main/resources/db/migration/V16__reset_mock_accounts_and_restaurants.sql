-- =========================================================================
-- V16: RESET MOCK ACCOUNTS & RESTAURANTS OWNERSHIP / MERCADO PAGO STATE
-- Ensures clean dedicated owners for each seeded restaurant:
--   * FoodRush Burger Artesanal -> restaurante@foodrush.com (MP test connected, open)
--   * Pizzaria Bella Napoli     -> pizzaria@foodrush.com    (MP disconnected, closed)
-- Default password for all seeded users: 123456
-- =========================================================================

-- 1. Ensure both restaurant owner accounts exist and are active with default password
INSERT INTO users (id, name, email, password, phone, cpf, role, active, address_id)
VALUES
    ('22222222-2222-2222-2222-222222222222', 'Carlos Proprietário', 'restaurante@foodrush.com', '$2a$10$OlARW.DBIbytYIddfZNZwuheibIUCnTRsNgZOpp.XUEqj8ilzjuz6', '11993334444', '11144477735', 'RESTAURANT', TRUE, 'a0000000-0000-0000-0000-000000000002'),
    ('55555555-5555-5555-5555-555555555555', 'Marina Proprietária', 'pizzaria@foodrush.com', '$2a$10$OlARW.DBIbytYIddfZNZwuheibIUCnTRsNgZOpp.XUEqj8ilzjuz6', '11994445555', '39053344705', 'RESTAURANT', TRUE, 'a0000000-0000-0000-0000-000000000003')
ON CONFLICT (id) DO UPDATE
SET active = TRUE,
    password = EXCLUDED.password,
    role = EXCLUDED.role;

-- 2. FoodRush Burger Artesanal -> dedicated owner Carlos (restaurante@foodrush.com)
--    Pre-connected with Mercado Pago test collector ID so checkout works immediately.
UPDATE restaurants
SET owner_id = '22222222-2222-2222-2222-222222222222',
    mp_collector_id = COALESCE(NULLIF(mp_collector_id, ''), 'SEED_COLLECTOR_BURGER_001'),
    mp_connected = TRUE,
    mp_connected_at = COALESCE(mp_connected_at, NOW()),
    is_open = TRUE
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1';

-- 3. Pizzaria Bella Napoli -> dedicated owner Marina (pizzaria@foodrush.com)
--    Starts clean (MP disconnected, closed, no mock images/banner/avatar) for testing
--    both Mercado Pago OAuth connection and real S3/Railway Bucket image uploads.
UPDATE restaurants
SET owner_id = '55555555-5555-5555-5555-555555555555',
    mp_collector_id = NULL,
    mp_access_token = NULL,
    mp_refresh_token = NULL,
    mp_connected = FALSE,
    mp_connected_at = NULL,
    is_open = FALSE,
    image_key = NULL,
    banner_key = NULL
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2';

UPDATE menu_items
SET image_key = NULL
WHERE restaurant_id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2';

UPDATE users
SET image_key = NULL
WHERE id = '55555555-5555-5555-5555-555555555555';
