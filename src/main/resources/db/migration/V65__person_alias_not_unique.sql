-- A person transferred to a sheet where their name or alias is already in use merges into the person there, keeping
-- their name and aliases as aliases even where they differ from one already held only in case: aliases on a sheet are
-- no longer unique among themselves (the screens still refuse a new alias already in use on the sheet).
ALTER TABLE person_alias DROP CONSTRAINT person_alias_sheet_unique;
CREATE INDEX person_alias_sheet_key ON person_alias (sheet_id, alias_key);
