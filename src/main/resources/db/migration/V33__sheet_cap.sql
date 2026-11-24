-- The sheet's cap: a person's due-total is at most it (two decimals); NULL means no cap.
ALTER TABLE sheet ADD COLUMN due_cap DECIMAL(14, 2);
