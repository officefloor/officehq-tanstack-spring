-- The sheet's terms: the days after a claim's date it is due by. Starts at 14.
ALTER TABLE sheet ADD COLUMN terms INTEGER NOT NULL DEFAULT 14 CHECK (terms >= 0);
