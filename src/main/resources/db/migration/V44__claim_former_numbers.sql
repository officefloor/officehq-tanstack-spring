-- The numbers a claim gave up when re-dated into another period, space-separated; never reused.
ALTER TABLE claim ADD COLUMN former_numbers VARCHAR(2000) NOT NULL DEFAULT '';
