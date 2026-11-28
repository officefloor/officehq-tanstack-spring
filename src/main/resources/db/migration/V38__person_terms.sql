-- A person's own terms, in days: a claim of theirs is due by its date plus these, before their grade's terms or the
-- sheet's terms. Null: the person has none.
ALTER TABLE person ADD COLUMN terms INT;
