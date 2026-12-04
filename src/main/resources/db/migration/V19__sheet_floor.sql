-- The sheet's floor: a claim's live due is at least this (two decimals). Starts at 1.00.
ALTER TABLE sheet ADD COLUMN floor DECIMAL(15, 2) NOT NULL DEFAULT 1.00 CHECK (floor >= 0);
