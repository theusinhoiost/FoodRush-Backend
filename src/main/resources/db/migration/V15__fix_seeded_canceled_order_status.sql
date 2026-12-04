-- Fix seeded order status spelling from CANCELLED to CANCELED (matching OrderStatus enum)
UPDATE orders
SET status = 'CANCELED'
WHERE status = 'CANCELLED';
