-- A person's contact: stored trimmed and lower-cased; NULL when they have none. No two people on a
-- sheet share one (checked by the person service).
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
