ALTER TABLE restaurants
    ADD COLUMN IF NOT EXISTS auto_schedule_enabled BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS restaurant_operating_hours (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    restaurant_id UUID NOT NULL REFERENCES restaurants(id) ON DELETE CASCADE,
    day_of_week VARCHAR(15) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    open_time TIME NOT NULL DEFAULT '11:00:00',
    close_time TIME NOT NULL DEFAULT '23:00:00',
    CONSTRAINT uq_restaurant_operating_day UNIQUE (restaurant_id, day_of_week)
);

CREATE INDEX IF NOT EXISTS idx_operating_hours_restaurant
    ON restaurant_operating_hours(restaurant_id);

CREATE TABLE IF NOT EXISTS restaurant_closures (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    restaurant_id UUID NOT NULL REFERENCES restaurants(id) ON DELETE CASCADE,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    reason VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_restaurant_closure_dates CHECK (end_date >= start_date)
);

CREATE INDEX IF NOT EXISTS idx_closures_restaurant_dates
    ON restaurant_closures(restaurant_id, start_date, end_date);
