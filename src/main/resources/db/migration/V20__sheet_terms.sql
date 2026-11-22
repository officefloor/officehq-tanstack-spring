-- The sheet's terms: how many days after its date a claim is due by. Starts at 14.
ALTER TABLE sheet ADD COLUMN terms INT DEFAULT 14 NOT NULL;
