-- Widen users.cpf to store AES-256-GCM ciphertext and add HMAC-SHA256 blind index for uniqueness
ALTER TABLE users
  ALTER COLUMN cpf SET DATA TYPE VARCHAR(255);

ALTER TABLE users
  DROP CONSTRAINT IF EXISTS users_cpf_key;

ALTER TABLE users
  ADD COLUMN IF NOT EXISTS cpf_hash VARCHAR(64);

ALTER TABLE users
  ADD CONSTRAINT uk_users_cpf_hash UNIQUE (cpf_hash);
