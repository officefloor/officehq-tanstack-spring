-- A person's place in the sheet's list: the list (and everything that works in list order) runs by
-- it, lowest first. Only the order matters, not the values. People already on a sheet keep the order
-- they were added in; a new person goes after everyone on the sheet.
ALTER TABLE person ADD COLUMN position BIGINT;
UPDATE person SET position = id;
ALTER TABLE person ALTER COLUMN position SET NOT NULL;
