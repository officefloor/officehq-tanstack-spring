-- The person's version: bumped on every save, so an editor that loaded an older version is refused
-- (optimistic locking) instead of overwriting someone else's save.
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
