-- The sheet's late percent (two decimals): an overdue claim's due gains this percent of its figure
-- for every full 30 days it is overdue. 0.00 (no late charge) unless changed.
ALTER TABLE sheet ADD COLUMN late_pct DECIMAL(14, 2) DEFAULT 0.00 NOT NULL;
