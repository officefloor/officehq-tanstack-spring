-- A person's contact: stored with surrounding spaces removed and lower-cased; null: none. No two
-- people on a sheet share one.
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
CREATE UNIQUE INDEX person_sheet_contact_uq ON person (sheet_id, contact);
