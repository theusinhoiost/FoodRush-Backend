-- =========================================================================
-- V24: UPDATE SEEDED MOCK ACCOUNT PASSWORDS TO STRONG PASSWORD POLICY
-- New policy: min 8 chars, at least 1 uppercase letter and 1 special char.
-- New default password for all seeded accounts: FoodRush@2026
-- =========================================================================

UPDATE users
SET password = '$2a$10$2Tt4oQOlNO0iaVyghI8PkOc1dZmfBIW/k5I6vvJFz/NaNaw9z.una'
WHERE email IN (
  'cliente@foodrush.com',
  'restaurante@foodrush.com',
  'pizzaria@foodrush.com',
  'entregador@foodrush.com',
  'admin@foodrush.com'
);
