-- A third role, viewer: sees the sheet and may change nothing. The role column's check is
-- replaced (the original one is unnamed) by swapping in a column that also allows 'viewer'.
ALTER TABLE sheet_role ADD COLUMN role_code VARCHAR(20);
UPDATE sheet_role SET role_code = role;
ALTER TABLE sheet_role DROP COLUMN role;
ALTER TABLE sheet_role ALTER COLUMN role_code RENAME TO role;
ALTER TABLE sheet_role ALTER COLUMN role SET NOT NULL;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_role CHECK (role IN ('clerk', 'steward', 'viewer'));
