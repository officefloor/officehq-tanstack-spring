-- A person's version: raised by one on every save, so an editor that loaded an older version can be
-- told someone else saved the person in the meantime (its save is refused).
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
