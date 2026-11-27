-- A soft-closed period: its due-total and each person's figure for it are fixed (as for a close), but
-- claims dated inside it can still be added, edited, opened, settled and voided. A soft-closed period
-- has closed TRUE and soft TRUE. A claim added while its period is soft-closed is a late entry.
ALTER TABLE period ADD COLUMN soft BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN late_entry BOOLEAN DEFAULT FALSE NOT NULL;
