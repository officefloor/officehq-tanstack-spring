-- A third role, viewer: sees every screen and figure and may change nothing.
ALTER TABLE sheet_role ADD COLUMN role_v2 VARCHAR(20);
UPDATE sheet_role SET role_v2 = role;
ALTER TABLE sheet_role DROP COLUMN role;
ALTER TABLE sheet_role ALTER COLUMN role_v2 RENAME TO role;
ALTER TABLE sheet_role ALTER COLUMN role SET NOT NULL;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_role_check CHECK (role IN ('clerk', 'steward', 'viewer'));
