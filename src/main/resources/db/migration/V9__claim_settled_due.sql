-- A claim's due as fixed when it was settled: its amount times its person's grade's rate at that
-- moment, rounded half up to two decimals. NULL while the claim is not settled, and for a claim
-- settled while its grade had no rate (its due then stays live). Later rate changes do not alter it.
ALTER TABLE claim ADD COLUMN settled_due NUMERIC(14, 2);
