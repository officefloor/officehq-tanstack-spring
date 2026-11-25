-- The version of a person: it goes up by one each time the person is saved. An editor remembers
-- the version it loaded, and a save from an editor holding an older version is refused.
ALTER TABLE person ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;
