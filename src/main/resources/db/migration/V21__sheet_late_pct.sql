-- The sheet's late percent (two decimals): an overdue claim's due gains this percent of its figure
-- for every full 30 days it is overdue. Starts at 0.00 (no late charge).
ALTER TABLE sheet ADD COLUMN late_pct DECIMAL(19, 2) DEFAULT 0.00 NOT NULL CHECK (late_pct >= 0);
