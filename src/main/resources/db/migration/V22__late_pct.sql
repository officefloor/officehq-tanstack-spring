-- The sheet's late percent (two decimals): an overdue claim's due gains this percent of its figure
-- for every full 30 days it is overdue. It starts at 0.00.
ALTER TABLE sheet ADD COLUMN late_pct DECIMAL(7, 2) DEFAULT 0.00 NOT NULL;
