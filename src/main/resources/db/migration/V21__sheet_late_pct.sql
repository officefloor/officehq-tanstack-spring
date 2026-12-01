-- The late percent: an overdue claim's due gains this percent of its figure for every full 30 days overdue.
ALTER TABLE sheet ADD COLUMN late_pct NUMERIC(7, 2) NOT NULL DEFAULT 0.00;
