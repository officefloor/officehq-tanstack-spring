-- The sheet's late percent: charged on an overdue claim's figure for every full 30 days it is overdue. Starts at 0.00.
ALTER TABLE sheet ADD COLUMN late_pct DECIMAL(14, 2) DEFAULT 0.00 NOT NULL;
