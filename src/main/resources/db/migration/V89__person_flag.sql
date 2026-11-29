-- A steward's flag on a person: a reason and the date it is in force until (inclusive). While the sheet's today is on
-- or before that date only a steward may open the person's claims; after it the flag shows nothing and does nothing.
-- Null: never flagged. A new flag replaces the old one.
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(200);
ALTER TABLE person ADD COLUMN flag_until DATE;
