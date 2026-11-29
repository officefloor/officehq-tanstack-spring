-- A person's place in the sheet's list: the list, the roll-up and every action taken in list order follow it.
-- People already on a sheet keep the order they were added in; a new person goes to the end.
ALTER TABLE person ADD COLUMN position BIGINT;
UPDATE person SET position = id;
ALTER TABLE person ALTER COLUMN position SET NOT NULL;
CREATE INDEX person_sheet_position ON person (sheet_id, position);
