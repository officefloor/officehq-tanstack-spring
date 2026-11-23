-- Bulk settle batches: a bulk settle that settles at least one claim (PENDING counts) is a batch,
-- numbered 1, 2, ... on its sheet. Each claim it settled keeps the batch's number; a claim settled
-- one at a time has none (null).
ALTER TABLE sheet ADD COLUMN last_settle_batch BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN settle_batch BIGINT;
