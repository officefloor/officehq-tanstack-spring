-- Each pool (or crew) member's cut for a closed or soft-closed period, fixed at the moment it was
-- closed (one row per member with a cut then, keyed by its pool and the person or pool in it).
-- Removed when the period is reopened, its cuts then live again.
CREATE TABLE period_pool_cut (
    period_id  BIGINT         NOT NULL REFERENCES period (id),
    member_key VARCHAR(500)   NOT NULL,
    cut        DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, member_key)
);
