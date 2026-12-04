-- =========================================================================
-- V14: UPDATE MOCK DATA FOR NEW FEATURES (MP CONNECTION, LOW-STOCK ALERTS, CANCELLATION AUDIT)
-- Idempotent migration safe for both fresh databases and existing test environments.
-- =========================================================================

-- 1. Mark seeded restaurants with test Mercado Pago collector IDs so checkout/order flows
--    work immediately out-of-the-box (owners can still disconnect and link real OAuth accounts).
UPDATE restaurants
SET mp_collector_id = 'SEED_COLLECTOR_BURGER_001',
    mp_connected = TRUE,
    mp_connected_at = COALESCE(mp_connected_at, NOW()),
    is_open = TRUE
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1'
  AND mp_collector_id IS NULL;

UPDATE restaurants
SET mp_collector_id = 'SEED_COLLECTOR_PIZZA_002',
    mp_connected = TRUE,
    mp_connected_at = COALESCE(mp_connected_at, NOW()),
    is_open = TRUE
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2'
  AND mp_collector_id IS NULL;

-- 2. Configure realistic initial_stock & low-stock examples so the low-stock alert banner
--    and stock progress bars are immediately visible on the restaurant dashboard.
UPDATE menu_item_sizes
SET initial_stock = 30,
    stock_quantity = 4,
    low_stock_alert_percent = 20
WHERE id = 'dddddddd-dddd-dddd-dddd-ddddddddddd2';

UPDATE menu_item_sizes
SET initial_stock = 25,
    stock_quantity = 3,
    low_stock_alert_percent = 20
WHERE id = 'dddddddd-dddd-dddd-dddd-ddddddddddd5';

-- 3. Seed a sample cancelled order with cancellation audit metadata (reason, cancelled_by, cancelled_at).
INSERT INTO orders (
    id, customer_id, restaurant_id, status, subtotal, delivery_fee, total,
    delivery_address, idempotency_key, cancellation_reason, cancelled_by, cancelled_at
)
VALUES (
    '99999999-9999-9999-9999-999999999992',
    '11111111-1111-1111-1111-111111111111',
    'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1',
    'CANCELLED',
    41.90,
    6.90,
    48.80,
    'Avenida Paulista, 1000, Apto 101 - Bela Vista, São Paulo/SP - CEP 01310-100',
    'seed-order-cancelled-002',
    'Ingrediente esgotado temporariamente na cozinha.',
    'RESTAURANT',
    NOW() - INTERVAL '2 hours'
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO order_items (id, order_id, menu_item_id, menu_item_size_id, quantity, unit_price, total_price)
VALUES (
    '88888888-8888-8888-8888-888888888882',
    '99999999-9999-9999-9999-999999999992',
    'cccccccc-cccc-cccc-cccc-ccccccccccc1',
    'dddddddd-dddd-dddd-dddd-ddddddddddd2',
    1,
    41.90,
    41.90
)
ON CONFLICT (id) DO NOTHING;
