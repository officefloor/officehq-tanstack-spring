-- A bulk settle that settles at least one claim is a batch, numbered 1, 2, ... on its sheet.
ALTER TABLE sheet ADD COLUMN last_settle_batch BIGINT NOT NULL DEFAULT 0;
-- The batch that settled the claim; empty when settled one at a time (or not settled).
ALTER TABLE claim ADD COLUMN settle_batch BIGINT;
