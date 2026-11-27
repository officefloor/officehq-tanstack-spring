-- A claim moved to another person is listed as that person's newest claim: its list rank (none: its
-- id) places it in the newest-first list, ties going to the higher id.
ALTER TABLE claim ADD COLUMN list_rank BIGINT;
