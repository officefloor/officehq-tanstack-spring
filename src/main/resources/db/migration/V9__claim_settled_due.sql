-- A settled claim's due, fixed when it is settled: its amount times its person's grade rate at
-- that moment, / 100, rounded half up. Null for a claim not settled, or settled when its grade
-- had no rate (its due then stays live).
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(14, 2);
