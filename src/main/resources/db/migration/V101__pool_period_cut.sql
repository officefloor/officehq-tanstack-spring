-- Each pool member's cut for a period, fixed when the period was closed or soft-closed (one row per
-- member of every pool and crew then, cut null when there was none); removed when it is reopened.
CREATE TABLE pool_period_cut (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id       VARCHAR(200)   NOT NULL,
    period_id      BIGINT         NOT NULL REFERENCES period (id),
    crew           BOOLEAN        NOT NULL,
    pool_id        BIGINT         NOT NULL,
    person_id      BIGINT         NULL,
    member_pool_id BIGINT         NULL,
    cut            DECIMAL(17, 2) NULL
);
CREATE INDEX pool_period_cut_period ON pool_period_cut (period_id);
