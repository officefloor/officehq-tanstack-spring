-- Settle batches: each bulk settle that settles at least one claim is a batch, numbered 1, 2, ...
-- on its sheet. The sheet keeps the last batch number (NULL before the first); a claim keeps the
-- batch that settled it (NULL when settled one at a time, or not settled).
ALTER TABLE sheet ADD COLUMN last_settle_batch INTEGER;
ALTER TABLE claim ADD COLUMN settle_batch INTEGER;
