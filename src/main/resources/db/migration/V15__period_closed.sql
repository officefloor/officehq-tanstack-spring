-- A period can be closed. Closing fixes its due-total at that moment (closed_total), so later
-- changes to rates do not alter it; no claim dated inside a closed period may change.
ALTER TABLE period ADD COLUMN closed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE period ADD COLUMN closed_total DECIMAL(15, 2);
