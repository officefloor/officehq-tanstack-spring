-- The sheet's cap (none: no cap): a person's due-total is at most it.
ALTER TABLE sheet ADD COLUMN cap NUMERIC(14, 2);
