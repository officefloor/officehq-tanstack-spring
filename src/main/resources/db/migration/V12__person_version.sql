-- The version of a person, raised on every save, so an editor can tell whether someone else has
-- saved the person since it loaded them.
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
