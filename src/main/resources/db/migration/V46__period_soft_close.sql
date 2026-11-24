-- A period may be soft-closed: its due-total and every person's figure for it are fixed at that
-- moment (closed_total and period_person_total, as for a close), but claims dated inside it may
-- still be added, edited, opened, settled and voided. A soft-closed period is not closed
-- (closed stays FALSE); closing it fixes the figures afresh, reopening it makes them live again.
ALTER TABLE period ADD COLUMN soft_closed BOOLEAN DEFAULT FALSE NOT NULL;
-- A claim added while the period its date falls in was soft-closed is a late entry.
ALTER TABLE claim ADD COLUMN late_entry BOOLEAN DEFAULT FALSE NOT NULL;
