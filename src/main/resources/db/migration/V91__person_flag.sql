-- A steward may flag a person with a reason until a date (inclusive): while the sheet's today is on
-- or before it, only a steward may open the person's claims. Null when never flagged.
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(255);
ALTER TABLE person ADD COLUMN flag_until DATE;
