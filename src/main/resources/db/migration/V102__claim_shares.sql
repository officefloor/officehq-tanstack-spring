-- A claim's shares: the other people on the sheet who hold a part of it, in the order added,
-- as <person id>:<share> (a percent with two decimals), comma separated; null when none.
ALTER TABLE claim ADD COLUMN shares VARCHAR(2000);
