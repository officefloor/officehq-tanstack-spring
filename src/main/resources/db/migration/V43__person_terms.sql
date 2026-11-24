-- A person's own terms in days (null: none). When set, a claim created for them is due by its date
-- plus these, ahead of their grade's terms and the sheet's.
ALTER TABLE person ADD COLUMN terms INT;
ALTER TABLE person ADD CONSTRAINT person_terms CHECK (terms IS NULL OR terms >= 0);
