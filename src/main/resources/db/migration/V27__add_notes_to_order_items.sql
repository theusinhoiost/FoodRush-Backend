-- Add optional kitchen preparation notes per order item (e.g., "sem cebola", "carne ao ponto")
ALTER TABLE order_items
    ADD COLUMN IF NOT EXISTS notes VARCHAR(255);
