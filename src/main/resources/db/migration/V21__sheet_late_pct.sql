-- The sheet's late percent (two decimals): an overdue claim's due gains this percent of its figure
-- for every full 30 days it is overdue.
ALTER TABLE sheet ADD COLUMN late_pct DECIMAL(19, 2) DEFAULT 0.00 NOT NULL;
