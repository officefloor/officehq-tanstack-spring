-- A claim's place in its person's list, newest first: a new claim takes the sheet's next; a claim
-- moved to another person takes it again, so it is listed as that person's newest. Existing claims
-- keep the order of their ids.
ALTER TABLE claim ADD COLUMN listed BIGINT;
UPDATE claim SET listed = id;
ALTER TABLE claim ALTER COLUMN listed SET NOT NULL;
