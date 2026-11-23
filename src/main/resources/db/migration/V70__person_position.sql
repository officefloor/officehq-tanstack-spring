-- A person's place in the sheet's list: the list runs by position, lowest first. Existing people
-- keep the order they were added in.
ALTER TABLE person ADD COLUMN position BIGINT;
UPDATE person SET position = id;
ALTER TABLE person ALTER COLUMN position SET NOT NULL;
