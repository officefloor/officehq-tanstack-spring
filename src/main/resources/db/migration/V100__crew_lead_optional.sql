-- A crew whose lead leaves the sheet (transferred away) keeps its members and has no lead.
ALTER TABLE crew ALTER COLUMN lead_person_id SET NULL;
