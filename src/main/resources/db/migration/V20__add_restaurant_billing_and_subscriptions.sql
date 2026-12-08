-- V20: Restaurant hybrid billing (commission vs monthly subscription), automatic 30-day trial, and monthly Pix invoices

ALTER TABLE restaurants
  ADD COLUMN IF NOT EXISTS billing_model VARCHAR(20) NOT NULL DEFAULT 'COMMISSION',
  ADD COLUMN IF NOT EXISTS monthly_fee NUMERIC(10, 2) NOT NULL DEFAULT 99.90,
  ADD COLUMN IF NOT EXISTS subscription_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  ADD COLUMN IF NOT EXISTS subscription_expires_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS restaurant_invoices (
  id UUID PRIMARY KEY,
  restaurant_id UUID NOT NULL REFERENCES restaurants(id) ON DELETE CASCADE,
  reference_month VARCHAR(7) NOT NULL,
  amount NUMERIC(10, 2) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  mp_payment_id VARCHAR(100),
  qr_code TEXT,
  due_date TIMESTAMPTZ NOT NULL,
  paid_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_restaurant_invoices_restaurant_id
  ON restaurant_invoices (restaurant_id);
CREATE INDEX IF NOT EXISTS idx_restaurant_invoices_status
  ON restaurant_invoices (status);
