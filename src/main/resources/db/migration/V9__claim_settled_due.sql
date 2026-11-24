-- A settled claim's due is fixed at the moment of settling: the amount at the person's grade's rate
-- then, rounded half up to two decimals. Later rate or grade changes do not alter it. It is empty
-- for a claim not settled, and for one settled while its grade had no rate (its due stays live).
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(14, 2);
