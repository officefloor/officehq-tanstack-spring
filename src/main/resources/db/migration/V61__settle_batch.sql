-- Settle batches: a bulk settle that settles at least one claim (PENDING counts) is a batch,
-- numbered 1, 2, ... on its sheet. Each claim it settled keeps the batch's number; a claim settled
-- one at a time has none. The sheet keeps the number of its last batch (0 before the first).
ALTER TABLE sheet ADD COLUMN last_settle_batch INT NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN settle_batch INT;
