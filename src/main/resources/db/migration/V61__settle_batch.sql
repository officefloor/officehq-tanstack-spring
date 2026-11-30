-- A bulk settle that settles at least one claim (PENDING counts) is a batch, numbered 1, 2, ... per sheet.
-- The claim keeps the number of the batch that settled it (null when settled one at a time or never);
-- the sheet keeps its last batch number (0 before any batch).
ALTER TABLE claim ADD COLUMN settle_batch INTEGER;
ALTER TABLE sheet ADD COLUMN last_settle_batch INTEGER DEFAULT 0 NOT NULL;
