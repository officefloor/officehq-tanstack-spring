-- A pool member may be another pool instead of a person: exactly one of person_id and
-- member_pool_id is set. A pool is a member of at most one pool (and once in each pool). The
-- journal trigger is created again to read the columns as they now are.
ALTER TABLE pool_member ALTER COLUMN person_id SET NULL;
ALTER TABLE pool_member ADD COLUMN member_pool_id BIGINT REFERENCES pool (id);
ALTER TABLE pool_member ADD CONSTRAINT pool_member_one_kind
    CHECK ((person_id IS NULL) <> (member_pool_id IS NULL));
ALTER TABLE pool_member ADD CONSTRAINT pool_member_pool_once UNIQUE (member_pool_id);
DROP TRIGGER journal_pool_member;
CREATE TRIGGER journal_pool_member AFTER INSERT, UPDATE, DELETE ON pool_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
