-- A steward may archive a sheet: an archived sheet is still shown in full, and every change to it is refused.
ALTER TABLE sheet ADD COLUMN archived BOOLEAN DEFAULT FALSE NOT NULL;
