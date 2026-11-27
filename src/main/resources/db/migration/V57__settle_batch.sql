-- Bulk settle batches: a bulk settle that settles at least one claim (PENDING counts) takes the
-- sheet's next batch number, kept on each claim it settled. None for a claim settled one at a time.
ALTER TABLE sheet ADD COLUMN last_settle_batch BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN settle_batch BIGINT;
