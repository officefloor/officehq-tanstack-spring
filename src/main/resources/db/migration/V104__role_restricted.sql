-- A fourth role, restricted: sees on the people list only their crews' people and themselves.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_role;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_role CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted'));
