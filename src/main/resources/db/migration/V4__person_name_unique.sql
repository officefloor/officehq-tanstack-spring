-- A person's name is unique on the sheet, compared without regard to case and ignoring the spaces
-- around it. Names are stored with those surrounding spaces removed; name_key is the compared form.
UPDATE person SET name = TRIM(name);
ALTER TABLE person ADD COLUMN name_key VARCHAR(200);
UPDATE person SET name_key = LOWER(name);
ALTER TABLE person ALTER COLUMN name_key SET NOT NULL;
CREATE UNIQUE INDEX person_sheet_name_key_uq ON person (sheet_id, name_key);
