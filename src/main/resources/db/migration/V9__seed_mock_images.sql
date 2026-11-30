-- =========================================================================
-- V9: SEED MOCK IMAGES FOR DEFAULT TEST ACCOUNTS, RESTAURANTS, AND DISHES
-- External URLs are passed through directly by StorageService until replaced
-- by real S3/Railway Bucket uploads.
-- =========================================================================

-- 1. SEEDED USERS (avatars)
UPDATE users
SET image_key = 'https://api.dicebear.com/9.x/avataaars/svg?seed=MatheusCliente'
WHERE id = '11111111-1111-1111-1111-111111111111' AND image_key IS NULL;

UPDATE users
SET image_key = 'https://api.dicebear.com/9.x/avataaars/svg?seed=CarlosProprietario'
WHERE id = '22222222-2222-2222-2222-222222222222' AND image_key IS NULL;

UPDATE users
SET image_key = 'https://api.dicebear.com/9.x/avataaars/svg?seed=LucasEntregador'
WHERE id = '33333333-3333-3333-3333-333333333333' AND image_key IS NULL;

UPDATE users
SET image_key = 'https://api.dicebear.com/9.x/avataaars/svg?seed=AdminFoodRush'
WHERE id = '44444444-4444-4444-4444-444444444444' AND image_key IS NULL;

-- 2. SEEDED RESTAURANTS
UPDATE restaurants
SET image_key = 'https://images.unsplash.com/photo-1550547660-d9450f859349?auto=format&fit=crop&w=800&q=80'
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1' AND image_key IS NULL;

UPDATE restaurants
SET image_key = 'https://images.unsplash.com/photo-1513104890138-7c749659a591?auto=format&fit=crop&w=800&q=80'
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2' AND image_key IS NULL;

-- 3. SEEDED MENU ITEMS (FoodRush Burger Artesanal)
UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1568901346375-23c9450c58cd?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc1' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1573080496219-bb080dd4f877?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc2' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1553979459-d2229ba7433b?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc4' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1606755962773-d324e0a13086?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc5' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1520072959219-c595dc870360?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc6' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1639024471283-03518883512d?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc7' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1572490122747-3968b75cc699?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc8' AND image_key IS NULL;

-- 4. SEEDED MENU ITEMS (Pizzaria Bella Napoli)
UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1574071318508-1cdbab80d002?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc3' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1628840042765-356cda07504e?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccc9' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1565299624946-b28f40a0ae38?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-ccccccccccca' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1595854341625-f33ee10dbf94?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-cccccccccccb' AND image_key IS NULL;

UPDATE menu_items
SET image_key = 'https://images.unsplash.com/photo-1593560708920-61dd98c46a4e?auto=format&fit=crop&w=800&q=80'
WHERE id = 'cccccccc-cccc-cccc-cccc-cccccccccccd' AND image_key IS NULL;
