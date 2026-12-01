-- The sheet's floor (two decimals): a claim's live due is at least it. Every sheet starts at 1.00.
ALTER TABLE sheet ADD COLUMN floor_due DECIMAL(17, 2) DEFAULT 1.00 NOT NULL;
