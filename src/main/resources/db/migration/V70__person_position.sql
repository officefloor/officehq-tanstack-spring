-- A person's place in the sheet's list: people are listed by it (lowest first), not by id.
-- Existing people keep the order they were added in.
ALTER TABLE person ADD COLUMN list_position INT;
UPDATE person p SET list_position = (SELECT COUNT(*) FROM person q WHERE q.sheet_id = p.sheet_id AND q.id <= p.id);
ALTER TABLE person ALTER COLUMN list_position SET NOT NULL;
CREATE INDEX person_sheet_position_idx ON person (sheet_id, list_position);
