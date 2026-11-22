-- The version of a person: raised on each save, so an editor that loaded an older version is
-- refused rather than overwriting a change it never saw.
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
