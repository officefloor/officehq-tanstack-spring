-- The version of a person: raised on every saved change, so an editor that loaded an older
-- version is refused instead of overwriting someone else's save.
ALTER TABLE person ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
