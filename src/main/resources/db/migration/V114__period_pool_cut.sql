-- Each pool member's cut, fixed when the period was closed or soft-closed as it stood at that moment
-- (one row per member with a cut then: the pool by name, the member by its key, its person id or
-- 'pool-' and the name of the pool it is); removed again when the period is reopened. The period's
-- per-period cut shows these while it is closed or soft-closed.
CREATE TABLE period_pool_cut (
    period_id  BIGINT         NOT NULL REFERENCES period (id),
    sheet_id   VARCHAR(255)   NOT NULL,
    pool_name  VARCHAR(255)   NOT NULL,
    member_key VARCHAR(255)   NOT NULL,
    cut        DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, pool_name, member_key)
);
CREATE TRIGGER period_pool_cut_history AFTER INSERT, UPDATE, DELETE ON period_pool_cut FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
