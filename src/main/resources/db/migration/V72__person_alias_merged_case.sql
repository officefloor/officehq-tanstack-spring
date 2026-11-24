-- A transfer that merges the arriving person into one already on the other sheet joins every name
-- and alias they went by to the other's aliases, so one person may now hold aliases that differ only
-- in case. An alias is unique on its sheet exactly as written (per person, too); the check against
-- other people's names and aliases, ignoring case, is kept by the server under the sheet's lock.
ALTER TABLE person_alias DROP CONSTRAINT person_alias_unique;
ALTER TABLE person_alias ADD CONSTRAINT person_alias_unique UNIQUE (sheet_id, alias);
CREATE INDEX person_alias_key ON person_alias (sheet_id, alias_key);
