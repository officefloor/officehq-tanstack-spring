-- A period can be closed. Closing fixes its due-total at that moment (later rate changes do not
-- alter it); no claim dated inside a closed period can then be added, edited or change status.
ALTER TABLE period ADD COLUMN closed BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE period ADD COLUMN closed_total NUMERIC(14, 2);
