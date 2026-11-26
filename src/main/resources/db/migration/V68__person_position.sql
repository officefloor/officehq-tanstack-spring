-- A person's place in the sheet's list (lowest first). Existing people keep the order they were added.
ALTER TABLE person ADD COLUMN position BIGINT NOT NULL DEFAULT 0;
UPDATE person SET position = id;
CREATE INDEX person_sheet_position ON person (sheet_id, position, id);
