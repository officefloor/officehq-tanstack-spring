-- The sheet's terms (whole days): a claim's due-by is its date plus them. Every sheet starts at 14.
ALTER TABLE sheet ADD COLUMN terms_days INT DEFAULT 14 NOT NULL;
