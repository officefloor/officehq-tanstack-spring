-- A person's contact: stored trimmed and lower-cased, or null when they have none. A contact is
-- unique on its sheet.
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
CREATE UNIQUE INDEX person_sheet_contact ON person (sheet_id, contact);
