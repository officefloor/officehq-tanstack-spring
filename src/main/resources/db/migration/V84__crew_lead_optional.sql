-- A crew whose lead leaves the sheet (transferred to another) keeps its members and has no lead.
ALTER TABLE crew ALTER COLUMN lead_id SET NULL;
