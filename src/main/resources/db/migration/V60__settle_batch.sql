-- Bulk settles that settled at least one claim are batches, numbered 1, 2, ... per sheet; a claim
-- settled (or sent to PENDING) by one keeps its batch number, null when settled one at a time.
ALTER TABLE sheet ADD COLUMN last_settle_batch BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN settle_batch BIGINT;
