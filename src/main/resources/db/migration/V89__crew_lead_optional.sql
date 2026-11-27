-- A crew whose lead leaves the sheet (transferred away) keeps its members and is left without a lead.
ALTER TABLE crew ALTER COLUMN lead_id SET NULL;
