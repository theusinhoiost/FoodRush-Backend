-- =========================================================================
-- V28: COUPONS SYSTEM (RESTAURANT COUPONS & GLOBAL PLATFORM COUPONS)
-- Supports PERCENTAGE (with optional cap), FIXED, and FREE_DELIVERY discounts,
-- per-user and global usage limits, audit history, and order discount tracking.
-- =========================================================================

CREATE TABLE IF NOT EXISTS coupons (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(40) NOT NULL UNIQUE,
    description VARCHAR(200),
    restaurant_id UUID REFERENCES restaurants(id) ON DELETE CASCADE,
    discount_type VARCHAR(20) NOT NULL,
    discount_value NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    max_discount NUMERIC(10, 2),
    min_order_value NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    max_uses INT,
    current_uses INT NOT NULL DEFAULT 0,
    max_uses_per_user INT NOT NULL DEFAULT 1,
    starts_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_coupons_restaurant_active
    ON coupons (restaurant_id, active);

CREATE TABLE IF NOT EXISTS coupon_usages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    coupon_id UUID NOT NULL REFERENCES coupons(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    discount_applied NUMERIC(10, 2) NOT NULL,
    used_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_coupon_usages_coupon_user
    ON coupon_usages (coupon_id, user_id);

CREATE INDEX IF NOT EXISTS idx_coupon_usages_order
    ON coupon_usages (order_id);

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS coupon_code VARCHAR(40),
    ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00;

-- Seed 1 global platform coupon + 1 store coupon for immediate testing
INSERT INTO coupons (
    id, code, description, restaurant_id, discount_type, discount_value,
    max_discount, min_order_value, max_uses, current_uses, max_uses_per_user,
    starts_at, expires_at, active
)
VALUES (
    'c0000000-0000-0000-0000-000000000001',
    'FOODRUSH10',
    '10% OFF em qualquer restaurante (até R$ 20,00)',
    NULL,
    'PERCENTAGE',
    10.00,
    20.00,
    25.00,
    500,
    0,
    3,
    NOW() - INTERVAL '1 day',
    NOW() + INTERVAL '365 days',
    TRUE
)
ON CONFLICT (code) DO NOTHING;

INSERT INTO coupons (
    id, code, description, restaurant_id, discount_type, discount_value,
    max_discount, min_order_value, max_uses, current_uses, max_uses_per_user,
    starts_at, expires_at, active
)
SELECT
    'c0000000-0000-0000-0000-000000000002',
    'BURGER15',
    'R$ 15,00 OFF no FoodRush Burger Artesanal (pedidos acima de R$ 40)',
    r.id,
    'FIXED',
    15.00,
    NULL,
    40.00,
    200,
    0,
    2,
    NOW() - INTERVAL '1 day',
    NOW() + INTERVAL '365 days',
    TRUE
FROM restaurants r
WHERE r.id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1'
ON CONFLICT (code) DO NOTHING;
