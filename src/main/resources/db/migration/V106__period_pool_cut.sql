-- Closing or soft-closing a period fixes every pool member's cut for it as it stood at that moment
-- (by pool and member: a crew's pool and its members carry negated ids, so neither is a foreign key).
-- A member with no cut then has no row. Reopening the period removes its rows: the cuts are live again.
CREATE TABLE period_pool_cut (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    pool_id   BIGINT         NOT NULL,
    member_id BIGINT         NOT NULL,
    cut       DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, pool_id, member_id)
);
