-- Stock alert threshold & initial stock tracking for menu item sizes
ALTER TABLE menu_item_sizes
  ADD COLUMN IF NOT EXISTS initial_stock INTEGER NOT NULL DEFAULT 0;

UPDATE menu_item_sizes
  SET initial_stock = GREATEST(stock_quantity, 1)
  WHERE initial_stock = 0;

ALTER TABLE menu_item_sizes
  ADD COLUMN IF NOT EXISTS low_stock_alert_percent INTEGER NOT NULL DEFAULT 20;

-- Order cancellation audit fields
ALTER TABLE orders
  ADD COLUMN IF NOT EXISTS cancellation_reason TEXT;

ALTER TABLE orders
  ADD COLUMN IF NOT EXISTS cancelled_by VARCHAR(30);

ALTER TABLE orders
  ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;
