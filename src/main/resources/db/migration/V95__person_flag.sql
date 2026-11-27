-- A steward's flag on a person: its reason and the last day (inclusive) it is in force; null when never flagged.
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(200);
ALTER TABLE person ADD COLUMN flag_until DATE;
