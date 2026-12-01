-- A fourth role, restricted: sees on the people list only the people of the crews they lead or
-- belong to (by a person with the user's name) and that person; may otherwise do what a clerk does.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_role_check;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_role_check CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted'));
