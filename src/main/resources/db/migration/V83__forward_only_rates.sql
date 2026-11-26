-- Forward-only rates. Every claim takes a stamp from rate_claim_seq when it is added (a claim split
-- off another keeps the original's stamp); a rate saved with a from-date on or after the sheet's today
-- takes a stamp from the same sequence as forward_after, and applies only to claims stamped after it.
-- A rate with no forward_after applies to every claim. An older version keeps the forward_after it had.
CREATE SEQUENCE rate_claim_seq START WITH 1;
ALTER TABLE claim ADD COLUMN added_seq BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE rate ADD COLUMN forward_after BIGINT;
ALTER TABLE rate_version ADD COLUMN forward_after BIGINT;
