-- A fourth role, restricted, may be given: it sees on the people list only its own crews and itself.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_known;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_known CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted'));
