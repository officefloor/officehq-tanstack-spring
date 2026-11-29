-- Bulk settle batches: a bulk settle that settles at least one claim (PENDING counts) takes the sheet's next batch
-- number (1, 2, ...); each claim it settled keeps that number. A claim settled one at a time has none.
ALTER TABLE sheet ADD COLUMN last_settle_batch INT NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN settle_batch INT;
