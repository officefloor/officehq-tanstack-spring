-- The pot (two decimals, not dated): each balanced pool shares it out among its members; null: none.
ALTER TABLE sheet ADD COLUMN pot DECIMAL(15, 2);
