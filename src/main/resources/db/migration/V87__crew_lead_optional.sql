-- A crew whose lead leaves the sheet stays, with no lead.
ALTER TABLE crew ALTER COLUMN lead_person_id SET NULL;
