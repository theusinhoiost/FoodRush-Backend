-- =========================================================================
-- V11: SEED SECOND RESTAURANT OWNER FOR OWNERSHIP / RBAC TESTING
-- Transfers Pizzaria Bella Napoli to a dedicated RESTAURANT test account
-- Email: pizzaria@foodrush.com | Password: 123456
-- =========================================================================

INSERT INTO users (id, name, email, password, phone, cpf, role, active, address_id)
VALUES (
    '55555555-5555-5555-5555-555555555555',
    'Marina Proprietária',
    'pizzaria@foodrush.com',
    '$2a$10$OlARW.DBIbytYIddfZNZwuheibIUCnTRsNgZOpp.XUEqj8ilzjuz6',
    '11994445555',
    '39053344705',
    'RESTAURANT',
    TRUE,
    'a0000000-0000-0000-0000-000000000003'
)
ON CONFLICT (id) DO NOTHING;

UPDATE restaurants
SET owner_id = '55555555-5555-5555-5555-555555555555'
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2'
  AND owner_id = '22222222-2222-2222-2222-222222222222';
