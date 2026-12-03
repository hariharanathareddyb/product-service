INSERT INTO products (name, price)
SELECT 'Practice Keyboard', 52.00
WHERE NOT EXISTS (SELECT 1 FROM products);
