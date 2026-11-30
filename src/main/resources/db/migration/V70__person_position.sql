-- A person's place in the sheet's list (counting up from 1): people are listed by it, then by id.
-- People already stored keep the order they were added in; a new person goes to the end.
ALTER TABLE person ADD COLUMN list_position INT DEFAULT 0 NOT NULL;
UPDATE person p SET list_position = (SELECT COUNT(*) FROM person q WHERE q.sheet_id = p.sheet_id AND q.id <= p.id);
CREATE INDEX person_sheet_position ON person (sheet_id, list_position, id);
