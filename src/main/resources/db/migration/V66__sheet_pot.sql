-- The pot: an amount (two decimals) shared out among the members of each balanced pool by their
-- shares. Null (blank): none. Not dated.
ALTER TABLE sheet ADD COLUMN pot DECIMAL(17, 2);
