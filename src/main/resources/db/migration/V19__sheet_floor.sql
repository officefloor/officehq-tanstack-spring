-- The sheet's floor: the least a claim's live due can be. Starts at 1.00.
ALTER TABLE sheet ADD COLUMN floor DECIMAL(14, 2) DEFAULT 1.00 NOT NULL;
