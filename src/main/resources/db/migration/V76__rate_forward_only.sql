-- A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to claims added after it
-- was saved. Claims and forward-only rates take their place in one order from this sequence: a claim's added_seq when
-- it is added, a rate's forward_seq when it is saved forward-only (null: the rate applies to every claim).
CREATE SEQUENCE added_seq START WITH 1;
ALTER TABLE claim ADD COLUMN added_seq BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE rate ADD COLUMN forward_seq BIGINT;
ALTER TABLE asof_claim ADD COLUMN added_seq BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE asof_rate ADD COLUMN forward_seq BIGINT;
