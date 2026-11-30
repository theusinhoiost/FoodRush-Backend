-- =========================================================================
-- V10: ADD BANNER IMAGE SUPPORT FOR RESTAURANTS + SEED MOCK BANNERS
-- =========================================================================

ALTER TABLE restaurants
    ADD COLUMN IF NOT EXISTS banner_key VARCHAR(255);

-- Seed wide cover banners for default mock restaurants
UPDATE restaurants
SET banner_key = 'https://images.unsplash.com/photo-1555396273-367ea4eb4db5?auto=format&fit=crop&w=1200&q=80'
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1' AND banner_key IS NULL;

UPDATE restaurants
SET banner_key = 'https://images.unsplash.com/photo-1517248135467-4c7edcad34c4?auto=format&fit=crop&w=1200&q=80'
WHERE id = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2' AND banner_key IS NULL;
