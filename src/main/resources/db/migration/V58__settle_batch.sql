-- A bulk settle that settles at least one claim is a batch, numbered 1, 2, ... on its sheet.
-- The sheet keeps the number of its last batch (0: none yet); a claim settled (or sent PENDING)
-- by a batch keeps that batch's number, null when it was settled one at a time.
ALTER TABLE sheet ADD COLUMN last_settle_batch INT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN settle_batch INT;
