-- V21: Support pay-on-delivery (cash with change / card machine on delivery) on orders

ALTER TABLE orders
  ADD COLUMN IF NOT EXISTS payment_method VARCHAR(30) NOT NULL DEFAULT 'ONLINE',
  ADD COLUMN IF NOT EXISTS change_for NUMERIC(10, 2);
