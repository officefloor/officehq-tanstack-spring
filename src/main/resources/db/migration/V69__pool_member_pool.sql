-- A pool member may be another pool of the same sheet instead of a person: exactly one of
-- person_id and member_pool_id is set. A pool is a member of at most one pool.
ALTER TABLE pool_member ALTER COLUMN person_id DROP NOT NULL;
ALTER TABLE pool_member ADD COLUMN member_pool_id BIGINT;
ALTER TABLE pool_member ADD CONSTRAINT pool_member_member_pool FOREIGN KEY (member_pool_id) REFERENCES pool (id);
ALTER TABLE pool_member ADD CONSTRAINT pool_member_member_pool_unique UNIQUE (member_pool_id);
ALTER TABLE pool_member ADD CONSTRAINT pool_member_one_kind
    CHECK ((person_id IS NULL) <> (member_pool_id IS NULL));
