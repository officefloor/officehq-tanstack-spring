-- A user name can be a viewer: one who sees everything and can change nothing. The role column is
-- replaced so its check allows it.
ALTER TABLE sheet_role ADD COLUMN role_new VARCHAR(20) NOT NULL DEFAULT 'clerk'
    CHECK (role_new IN ('clerk', 'steward', 'viewer'));
UPDATE sheet_role SET role_new = role;
ALTER TABLE sheet_role DROP COLUMN role;
ALTER TABLE sheet_role ALTER COLUMN role_new RENAME TO role;
