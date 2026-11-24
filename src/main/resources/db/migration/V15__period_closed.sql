-- A period may be closed. Closing fixes its due-total at that moment (closed_total): later rate
-- changes do not alter it. No claim dated inside a closed period may be added, edited, opened,
-- settled or voided (kept by the services, which hold the sheet row locked while they check).
ALTER TABLE period ADD COLUMN closed BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE period ADD COLUMN closed_total DECIMAL(14, 2);
