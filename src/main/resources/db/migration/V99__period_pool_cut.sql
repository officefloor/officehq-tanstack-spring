-- Each pool member's cut, fixed when a period is closed or soft-closed (cleared on reopen).
ALTER TABLE period ADD COLUMN cuts_fixed BOOLEAN DEFAULT FALSE NOT NULL;

CREATE TABLE period_pool_cut (
    period_id  BIGINT         NOT NULL REFERENCES period (id),
    member_key VARCHAR(100)   NOT NULL,
    cut        DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, member_key)
);
