-- A person's own terms (days after a claim's date it is due by); NULL: none, the grade's or the
-- sheet's terms apply.
ALTER TABLE person ADD COLUMN terms INTEGER CHECK (terms >= 0);
