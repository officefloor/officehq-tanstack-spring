-- A period can be closed. Closing fixes its due-total at that moment (closed_total): later rate
-- changes do not alter it. While closed, no claim dated inside it can be added, edited, opened,
-- settled or voided.
ALTER TABLE period ADD COLUMN closed BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE period ADD COLUMN closed_total DECIMAL(17, 2);
