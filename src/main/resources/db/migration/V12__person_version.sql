-- The version of a person, raised on every save. An editor remembers the version it loaded, and a
-- save made from an older version (someone else saved the person since) is refused.
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
