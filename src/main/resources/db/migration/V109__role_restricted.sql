-- A fourth role, restricted: acts as a clerk, but sees on the people list only the people of the
-- crews they lead or belong to and their own person. The role column's check now also allows it.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_role;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_role CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted'));
