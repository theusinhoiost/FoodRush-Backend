-- V22: Composite indexes for high-volume order, restaurant, and menu pagination/aggregation queries

CREATE INDEX IF NOT EXISTS idx_orders_customer_created_at
  ON orders (customer_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_orders_restaurant_status_created_at
  ON orders (restaurant_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_menu_items_restaurant_available
  ON menu_items (restaurant_id, available);

CREATE INDEX IF NOT EXISTS idx_users_role_active
  ON users (role, active);
