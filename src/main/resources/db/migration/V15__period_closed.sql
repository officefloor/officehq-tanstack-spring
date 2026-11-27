-- A closed period: closing fixes its due-total at that moment (later rate changes do not alter it),
-- and no claim dated inside it can then be added, edited, opened, settled or voided.
ALTER TABLE period ADD COLUMN closed BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE period ADD COLUMN closed_total DECIMAL(19, 2);
