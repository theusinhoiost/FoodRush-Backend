-- V23: Multiple saved addresses per user with default address selection

CREATE TABLE IF NOT EXISTS user_addresses (
  id UUID PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  label VARCHAR(60) NOT NULL DEFAULT 'Principal',
  cep VARCHAR(8),
  street VARCHAR(150) NOT NULL,
  number VARCHAR(20) NOT NULL,
  complement VARCHAR(100),
  neighborhood VARCHAR(100) NOT NULL,
  city VARCHAR(100) NOT NULL,
  state VARCHAR(2) NOT NULL,
  latitude NUMERIC(9, 6),
  longitude NUMERIC(9, 6),
  is_default BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_addresses_user_default
  ON user_addresses (user_id, is_default DESC, created_at DESC);

-- Backfill existing users' primary addresses into user_addresses
INSERT INTO user_addresses (
  id, user_id, label, cep, street, number, complement, neighborhood, city, state, latitude, longitude, is_default, created_at
)
SELECT
  a.id, u.id, 'Principal', a.cep, a.street, a.number, a.complement, a.neighborhood, a.city, a.state, a.latitude, a.longitude, TRUE, NOW()
FROM users u
JOIN addresses a ON a.id = u.address_id
WHERE NOT EXISTS (
  SELECT 1 FROM user_addresses ua WHERE ua.user_id = u.id
);
