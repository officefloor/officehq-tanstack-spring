-- An older version of a rate keeps the forward-only number and earlier values it had too, so that
-- withdrawing the newest version restores the one before it exactly. Versions kept before this hold
-- none: they applied to every claim.
ALTER TABLE rate_version ADD COLUMN forward_seq BIGINT;
ALTER TABLE rate_version ADD COLUMN earlier VARCHAR(4000);
