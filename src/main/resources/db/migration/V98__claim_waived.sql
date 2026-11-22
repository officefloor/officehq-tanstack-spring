-- A steward's waiver of a claim's late charge: the sheet's today when it was waived; null when not waived.
ALTER TABLE claim ADD COLUMN waived_on DATE;
