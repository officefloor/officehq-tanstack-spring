-- A period can be soft-closed: its due-total and each person's figure for it are fixed (in
-- closed_total and period_person_total, as for a close), but claims dated in it can still change.
ALTER TABLE period ADD COLUMN soft_closed BOOLEAN NOT NULL DEFAULT FALSE;
-- A claim added while its period was soft-closed is a late entry.
ALTER TABLE claim ADD COLUMN late_entry BOOLEAN NOT NULL DEFAULT FALSE;
