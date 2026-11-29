-- Add S3 object key columns for restaurant, menu item, and user images
ALTER TABLE restaurants
    ADD COLUMN IF NOT EXISTS image_key VARCHAR(255);

ALTER TABLE menu_items
    ADD COLUMN IF NOT EXISTS image_key VARCHAR(255);

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS image_key VARCHAR(255);
