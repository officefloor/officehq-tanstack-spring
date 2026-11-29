-- A pool's member may be another pool on the same sheet (instead of a person), with a share like a person's. A pool
-- is a member of at most one pool, and once in any pool. Each member is exactly one of a person or a pool.
ALTER TABLE pool_member ALTER COLUMN person_id SET NULL;
ALTER TABLE pool_member ADD COLUMN member_pool_id BIGINT REFERENCES pool (id);
ALTER TABLE pool_member ADD CONSTRAINT pool_member_one_pool UNIQUE (member_pool_id);
ALTER TABLE pool_member ADD CONSTRAINT pool_member_kind
    CHECK ((person_id IS NULL) <> (member_pool_id IS NULL));

-- A member row carries its sheet, so it is the sheet's own whether it names a person or a pool.
ALTER TABLE pool_member ADD COLUMN sheet_id VARCHAR(200) REFERENCES sheet (id);
UPDATE pool_member m SET sheet_id = (SELECT p.sheet_id FROM pool p WHERE p.id = m.pool_id);
ALTER TABLE pool_member ALTER COLUMN sheet_id SET NOT NULL;
