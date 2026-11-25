-- The sheet's terms: a claim's due-by is its date plus this many days.
ALTER TABLE sheet ADD COLUMN terms INT DEFAULT 14 NOT NULL;
