-- The sheet's pot (two decimals; null: none), not dated: each member of a balanced pool shows their
-- cut of it.
ALTER TABLE sheet ADD COLUMN pot DECIMAL(14, 2);
