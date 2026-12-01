-- The cap: a person's due-total is at most it (two decimals); null: no cap.
ALTER TABLE sheet ADD COLUMN cap_due DECIMAL(17, 2);
