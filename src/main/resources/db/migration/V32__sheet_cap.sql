-- The sheet's cap (two decimals): a person's due-total is at most it; null: no cap.
ALTER TABLE sheet ADD COLUMN due_cap DECIMAL(14, 2);
