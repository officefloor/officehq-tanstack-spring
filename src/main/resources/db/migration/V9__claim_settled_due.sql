-- A claim's due fixed when it is settled: its amount at its person's grade rate at that moment,
-- rounded half up to two decimals. Null while not settled, or when the grade had no rate then
-- (the due stays live, n/a until the grade has a rate).
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(19, 2);
