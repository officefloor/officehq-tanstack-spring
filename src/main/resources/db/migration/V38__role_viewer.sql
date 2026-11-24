-- A third role, viewer: sees every screen and figure and can change nothing.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_role;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_role CHECK (role IN ('clerk', 'steward', 'viewer'));
