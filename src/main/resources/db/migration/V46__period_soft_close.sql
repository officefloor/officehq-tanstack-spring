-- A period can be soft-closed: its due-total (closed_total) and each person's figure for it
-- (period_person_total) are fixed then, but claims dated inside it can still change.
ALTER TABLE period ADD COLUMN soft_closed BOOLEAN DEFAULT FALSE NOT NULL;
-- A claim added while its period was soft-closed is a late entry.
ALTER TABLE claim ADD COLUMN late_entry BOOLEAN DEFAULT FALSE NOT NULL;
