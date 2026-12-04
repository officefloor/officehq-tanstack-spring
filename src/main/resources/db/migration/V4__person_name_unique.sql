-- A person's name is unique on the sheet, compared without regard to case and ignoring spaces
-- before and after it. Names are stored trimmed; name_key holds the comparison form of the name
-- (trimmed, lower-cased) so the store itself refuses a duplicate.
UPDATE person SET name = TRIM(name);
ALTER TABLE person ADD COLUMN name_key VARCHAR(200);
UPDATE person SET name_key = LOWER(name);
ALTER TABLE person ALTER COLUMN name_key SET NOT NULL;
ALTER TABLE person ADD CONSTRAINT person_name_unique UNIQUE (sheet_id, name_key);
