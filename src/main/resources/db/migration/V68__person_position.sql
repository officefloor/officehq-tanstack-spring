-- A person's place in the sheet's list: people are listed by position (then id). Existing people
-- keep the order they were added in; a new person goes to the end.
ALTER TABLE person ADD COLUMN position INT;
UPDATE person p SET position = (SELECT COUNT(*) FROM person q WHERE q.sheet_id = p.sheet_id AND q.id <= p.id);
ALTER TABLE person ALTER COLUMN position SET NOT NULL;
CREATE INDEX person_sheet_position ON person (sheet_id, position, id);
