-- A claim's due fixed when it is settled: the figure it had at that moment, kept whatever rates
-- do later. Null for a claim that is not settled (its due stays live), or settled with no rate.
ALTER TABLE claim ADD COLUMN settled_due NUMERIC(14, 2);
