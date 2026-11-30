-- The sheet's terms: the number of days after its date a claim is due by; starts at 14.
ALTER TABLE sheet ADD COLUMN terms_days INT DEFAULT 14 NOT NULL CHECK (terms_days >= 0);
