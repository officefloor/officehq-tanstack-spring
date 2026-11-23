-- A closed period: its due-total fixed at the moment it was closed (later rate or grade changes
-- leave it alone). Null while the period is open.
ALTER TABLE period ADD COLUMN closed_total DECIMAL(14, 2);
