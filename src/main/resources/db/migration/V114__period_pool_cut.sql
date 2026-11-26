-- Closing or soft-closing a period also fixes every pool member's cut as it stood at that moment,
-- one row per member with a cut (a member with none has no row), keyed by the pool (pool-<id> or
-- crew-<id>) and the member (p<person id> or pool-<pool name>). Reopening removes them.
CREATE TABLE period_pool_cut (
    period_id  BIGINT         NOT NULL REFERENCES period (id),
    member_key VARCHAR(255)   NOT NULL,
    cut        DECIMAL(16, 2) NOT NULL,
    PRIMARY KEY (period_id, member_key)
);
