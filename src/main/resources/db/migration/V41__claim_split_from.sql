-- A claim split off another: the number of the OPEN claim it was split from (null when not split off).
ALTER TABLE claim ADD COLUMN split_from VARCHAR(220);
