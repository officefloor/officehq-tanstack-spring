-- A steward may waive a claim's late charge: the sheet's today it was waived on, null when not waived.
ALTER TABLE claim ADD COLUMN waived_on DATE;
