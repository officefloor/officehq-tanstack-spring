-- A fourth role, restricted: acts as a clerk, but sees on the people list only the people of the
-- crews they lead or belong to (by a person with the user's name) and that person themselves.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_check;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_check CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted'));
