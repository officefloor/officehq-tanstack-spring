-- The sheet's cap: the most a person's due-total can be. Null (blank) means no cap.
ALTER TABLE sheet ADD COLUMN cap DECIMAL(14, 2);
