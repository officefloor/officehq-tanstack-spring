-- A settled claim keeps the due it had when it was settled: its amount at its person's grade's
-- rate then, rounded half up to two decimals. Later rate changes do not alter it. Null for a
-- claim that is not settled, or that was settled while its grade had no rate (nothing was fixed,
-- so its due stays live).
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(17, 2);
-- Claims settled before this change take the due they show now.
UPDATE claim c SET settled_due = (
    SELECT ROUND(c.amount * r.rate / 100, 2)
    FROM person p JOIN rate r ON r.sheet_id = p.sheet_id AND r.grade = p.grade
    WHERE p.id = c.person_id)
WHERE c.status = 'SETTLED';
