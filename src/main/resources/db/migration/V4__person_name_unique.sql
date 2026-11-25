-- A person's name is unique on the sheet, compared without regard to case and ignoring spaces
-- before and after it. Names are stored trimmed; name_key is the lower-cased name the uniqueness
-- is enforced on.
UPDATE person SET name = TRIM(name);
ALTER TABLE person ADD COLUMN name_key VARCHAR(100) GENERATED ALWAYS AS (LOWER(name));
ALTER TABLE person ADD CONSTRAINT person_sheet_name_unique UNIQUE (sheet_id, name_key);
