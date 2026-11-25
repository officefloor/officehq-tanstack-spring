-- A settled claim's due is fixed when it is settled: the amount times the person's grade rate at
-- that moment (rounded half up to two decimals). Later rate or grade changes do not alter it.
-- NULL while the claim is not settled, or when the grade had no rate at settling (then the due
-- stays live, worked out from the current rate).
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(14, 2);
