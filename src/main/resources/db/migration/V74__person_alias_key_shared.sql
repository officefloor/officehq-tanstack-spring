-- A transfer that merges the arriving person into one already on the sheet joins their aliases,
-- so two aliases on a sheet may now share a key (e.g. "Addie" and "addie"). The service still keeps
-- an alias that is added or given from sharing a key with any name or alias on the sheet.
ALTER TABLE person_alias DROP CONSTRAINT person_alias_sheet_key_uq;
CREATE INDEX person_alias_sheet_key_idx ON person_alias (sheet_id, alias_key);
