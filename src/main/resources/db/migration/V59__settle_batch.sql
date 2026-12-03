-- Bulk settle batches: the sheet's last batch number (0 when none yet) and, per claim, the batch
-- that settled it (or made it PENDING); null for a claim never settled by a bulk settle.
ALTER TABLE sheet ADD COLUMN last_settle_batch BIGINT NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN settle_batch BIGINT;
