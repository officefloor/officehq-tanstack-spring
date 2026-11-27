-- A fourth role: a restricted user sees on the people list only the people of their own crews.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_value;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_value CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted'));
