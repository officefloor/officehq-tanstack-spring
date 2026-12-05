-- A user name can be restricted: the people list shows them only the people of the crews they lead
-- or belong to, and that person themselves. The role column is replaced so its check allows it.
ALTER TABLE sheet_role ADD COLUMN role_new VARCHAR(20) NOT NULL DEFAULT 'clerk'
    CHECK (role_new IN ('clerk', 'steward', 'viewer', 'restricted'));
UPDATE sheet_role SET role_new = role;
ALTER TABLE sheet_role DROP COLUMN role;
ALTER TABLE sheet_role ALTER COLUMN role_new RENAME TO role;
