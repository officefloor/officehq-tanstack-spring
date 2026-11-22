-- Each pool member's cut for a period, fixed when the period was closed or soft-closed (one row per
-- member of every pool at that moment, the cut as the pool showed it, blank for none); removed when
-- the period is reopened. A member is keyed by its pool's name and its own: a person's id, or a
-- member pool's name.
CREATE TABLE period_pool_cut (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100) NOT NULL,
    period_id   BIGINT       NOT NULL REFERENCES period (id),
    pool_name   VARCHAR(100) NOT NULL,
    member_key  VARCHAR(120) NOT NULL,
    cut         VARCHAR(20)  NOT NULL
);
CREATE INDEX period_pool_cut_period ON period_pool_cut (sheet_id, period_id);
