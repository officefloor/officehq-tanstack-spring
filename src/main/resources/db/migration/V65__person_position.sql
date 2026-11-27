-- A person's place in the sheet's list: people are listed (and every action working in list order
-- goes) by position, lowest first. Existing people keep the order they were added in.
ALTER TABLE person ADD COLUMN list_position BIGINT;
UPDATE person p SET list_position = (SELECT COUNT(*) FROM person q WHERE q.sheet_id = p.sheet_id AND q.id <= p.id);
ALTER TABLE person ALTER COLUMN list_position SET NOT NULL;
