-- Merging a person into another adds the merged person's pool share to the other's when both are
-- members of the pool, so a member's share may now exceed 100 (it stays more than 0).
ALTER TABLE pool_member DROP CONSTRAINT pool_member_share;
ALTER TABLE pool_member ALTER COLUMN share DECIMAL(14, 2) NOT NULL;
ALTER TABLE pool_member ADD CONSTRAINT pool_member_share CHECK (share > 0);
