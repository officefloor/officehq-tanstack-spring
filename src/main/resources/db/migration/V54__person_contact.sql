-- A person's contact: stored with surrounding spaces removed and lower-cased; null: none. No two people on a sheet
-- share one (people with none are not compared).
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
ALTER TABLE person ADD CONSTRAINT person_sheet_contact_unique UNIQUE (sheet_id, contact);
