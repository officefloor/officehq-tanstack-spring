-- A person's name is unique on its sheet, compared without regard to case and ignoring the spaces
-- around it. Names are stored trimmed; name_key is the lower-cased name the uniqueness is kept on.
UPDATE person SET name = TRIM(name);
ALTER TABLE person ADD COLUMN name_key VARCHAR(200) GENERATED ALWAYS AS (LOWER(name));
ALTER TABLE person ADD CONSTRAINT person_name_unique UNIQUE (sheet_id, name_key);
