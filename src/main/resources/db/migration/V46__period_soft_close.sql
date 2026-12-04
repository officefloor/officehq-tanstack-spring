-- A closed period may be soft-closed: its due-total and each person's figure are fixed as for a
-- close, but claims dated inside it may still be added and changed. A claim added while its period
-- is soft-closed is a late entry.
ALTER TABLE period ADD COLUMN soft BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE claim ADD COLUMN late_entry BOOLEAN NOT NULL DEFAULT FALSE;
