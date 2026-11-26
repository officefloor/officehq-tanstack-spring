-- A period can be closed. Closing fixes its due-total at that moment (the due of the counting claims
-- dated in it); later changes to rates do not alter it. No claim dated inside a closed period can be
-- added, edited, opened, settled or voided (enforced by the service).
ALTER TABLE period ADD COLUMN closed BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE period ADD COLUMN closed_total DECIMAL(14, 2);
