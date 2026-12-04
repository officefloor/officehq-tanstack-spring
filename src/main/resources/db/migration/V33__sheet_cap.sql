-- The sheet's cap: a person's due-total is at most this (two decimals); NULL (blank) for none.
ALTER TABLE sheet ADD COLUMN cap DECIMAL(15, 2) CHECK (cap >= 0);
