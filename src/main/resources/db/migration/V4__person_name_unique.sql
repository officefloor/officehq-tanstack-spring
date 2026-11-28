-- A person's name is unique on the sheet, compared without regard to case. Names are stored with
-- surrounding spaces removed; name_key is the lower-cased name the uniqueness is checked on.
UPDATE person SET name = TRIM(name);
ALTER TABLE person ADD COLUMN name_key VARCHAR(200) GENERATED ALWAYS AS (LOWER(name));
ALTER TABLE person ADD CONSTRAINT person_sheet_name_unique UNIQUE (sheet_id, name_key);
