-- A steward's flag on a person: a reason and the date it lasts until (inclusive). While the sheet's
-- today is on or before that date only a steward may open a claim of the person; after it the flag
-- has no effect. None: never flagged.
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(200);
ALTER TABLE person ADD COLUMN flag_until DATE;
