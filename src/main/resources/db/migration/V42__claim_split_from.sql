-- A claim split off an OPEN claim names the number of the claim it was split from; none otherwise.
ALTER TABLE claim ADD COLUMN split_from VARCHAR(255);
