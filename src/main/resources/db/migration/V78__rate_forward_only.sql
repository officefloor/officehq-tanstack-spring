-- When each claim was added, as a number that only grows (across all sheets): a claim added later has a
-- greater one. A cloned claim keeps the number of the claim it was cloned from. 
CREATE SEQUENCE claim_added_seq START WITH 1;
ALTER TABLE claim ADD COLUMN added_seq BIGINT DEFAULT NEXT VALUE FOR claim_added_seq NOT NULL;

-- A forward-only rate: one saved with a from-date on or after the sheet's today. It applies only to
-- claims added after it was saved — those whose added_seq is above its forward_seq (none: the rate
-- applies to every claim). Claims added before keep the rates that applied to them: for a rate that
-- replaced another at the same grade and from-date, its earlier values, newest first, each
-- "pct" (applying to every claim) or "pct@seq" (only to claims added after seq), separated by ";".
ALTER TABLE rate ADD COLUMN forward_seq BIGINT;
ALTER TABLE rate ADD COLUMN earlier VARCHAR(4000);
