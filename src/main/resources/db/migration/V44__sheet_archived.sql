-- Archived: once a steward archives the sheet, everything stays visible and every change is refused.
ALTER TABLE sheet ADD COLUMN archived BOOLEAN DEFAULT FALSE NOT NULL;
