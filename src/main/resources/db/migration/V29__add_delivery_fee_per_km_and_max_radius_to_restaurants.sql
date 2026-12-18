ALTER TABLE restaurants
    ADD COLUMN IF NOT EXISTS fee_per_km DECIMAL(10, 2) NOT NULL DEFAULT 1.50,
    ADD COLUMN IF NOT EXISTS max_delivery_radius_km DECIMAL(6, 2);

CREATE INDEX IF NOT EXISTS idx_restaurants_lat_lon ON restaurants (latitude, longitude);
