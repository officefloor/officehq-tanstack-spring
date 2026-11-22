-- A third role, viewer: sees everything on the sheet and may change nothing.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_check;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_check CHECK (role IN ('clerk', 'steward', 'viewer'));
