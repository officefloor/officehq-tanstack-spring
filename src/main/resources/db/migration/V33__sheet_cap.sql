-- The sheet's cap (two decimals): the most a person's due-total may be. Null (blank): no cap.
ALTER TABLE sheet ADD COLUMN due_cap DECIMAL(19, 2);
