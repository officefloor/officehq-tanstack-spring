-- The person's version: moves on with every save, so an editor that loaded an older version is
-- refused instead of overwriting what someone else saved in the meantime.
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
