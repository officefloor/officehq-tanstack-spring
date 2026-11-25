-- A steward may withdraw a rate's newest version: the log records the withdrawal, so the rates as of
-- a date are rebuilt with it. withdrawn: the row is a withdrawal, carrying the version that applies
-- again; removed: a withdrawal that left no version (the rate is gone).
ALTER TABLE rate_log ADD COLUMN withdrawn BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE rate_log ADD COLUMN removed BOOLEAN DEFAULT FALSE NOT NULL;
