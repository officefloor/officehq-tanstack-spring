-- A sheet may carry a cap (two decimals; none: no cap): a person's due-total is at most it.
ALTER TABLE sheet ADD COLUMN due_cap DECIMAL(19, 2);
