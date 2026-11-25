-- The numbers a claim gave up when re-dated into another period, comma-separated; never given out again.
ALTER TABLE claim ADD COLUMN former_numbers VARCHAR(1000);
