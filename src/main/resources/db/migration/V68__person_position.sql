-- People have a position in the list: the list (and everything done in list order) follows it,
-- ties (if any) broken by id. Existing people keep the order they were added in.
ALTER TABLE person ADD COLUMN position BIGINT;
UPDATE person SET position = id;
ALTER TABLE person ALTER COLUMN position SET NOT NULL;
CREATE INDEX person_sheet_position ON person (sheet_id, position, id);
