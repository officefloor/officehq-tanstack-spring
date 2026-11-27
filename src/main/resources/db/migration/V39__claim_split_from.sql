-- A claim split off another: the number of the OPEN claim it was split from (none otherwise).
ALTER TABLE claim ADD COLUMN split_from VARCHAR(120);
