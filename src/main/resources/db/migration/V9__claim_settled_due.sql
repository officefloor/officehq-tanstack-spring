-- A claim's due, fixed when it is settled: its amount times its person's grade's rate at that
-- moment (two decimals, half up). Later rate or grade changes do not alter it. None while the
-- claim is not settled, or when the grade had no rate when it was settled (the due stays live).
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(19, 2);
