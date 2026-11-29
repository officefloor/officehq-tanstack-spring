-- Closing (or soft-closing) a period fixes each pool member's cut as it stands at that moment: one row per member of
-- each pool listed then (pool name, member key: the person's id, or pool-<name> for a pool), the cut null when the
-- member had none. The per-period cut shows these from then on. Reopening deletes the rows.
CREATE TABLE period_pool_cut (
    period_id  BIGINT         NOT NULL REFERENCES period (id),
    pool_name  VARCHAR(200)   NOT NULL,
    member_key VARCHAR(220)   NOT NULL,
    cut        NUMERIC(14, 2),
    PRIMARY KEY (period_id, pool_name, member_key)
);
