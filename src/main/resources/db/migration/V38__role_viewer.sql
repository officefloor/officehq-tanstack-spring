-- A third role: a viewer sees everything and changes nothing.
ALTER TABLE sheet_role DROP CONSTRAINT sheet_role_value;
ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_value CHECK (role IN ('clerk', 'steward', 'viewer'));
