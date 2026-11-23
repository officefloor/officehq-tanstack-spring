-- A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
-- claims added after it was saved. Each claim carries the stamp of when it was added (claims made
-- before this change have none and count as added before every forward-only rate); a forward-only
-- rate (and each older version of one) carries the stamp of when it was saved, and applies to a
-- claim only when the claim's stamp is after it. A rate with no stamp applies to every claim.
ALTER TABLE claim ADD COLUMN added_stamp BIGINT;
ALTER TABLE rate ADD COLUMN forward_after BIGINT;
ALTER TABLE rate_version ADD COLUMN forward_after BIGINT;
