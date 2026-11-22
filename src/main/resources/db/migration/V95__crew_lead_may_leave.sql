-- A crew's lead may leave the sheet (a transfer): the crew stays, with no lead.
ALTER TABLE crew ALTER COLUMN lead_id SET NULL;
