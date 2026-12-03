-- A transfer that merges the arriving person into one already on the sheet joins their aliases, so
-- an alias may now be held more than once on a sheet (by the person merged into); still indexed.
ALTER TABLE person_alias DROP CONSTRAINT person_alias_sheet_key;
CREATE INDEX person_alias_sheet_key ON person_alias (sheet_id, alias_key);
