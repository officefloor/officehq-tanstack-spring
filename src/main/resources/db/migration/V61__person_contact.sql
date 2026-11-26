-- A person's contact: stored trimmed and lower-cased, null when none; unique among a sheet's people.
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
