-- A plan's amount changes, oldest first: changed on a day (the sheet's today then) to an amount.
-- The plan's own amount is the latest; claims already generated keep the amount they were made with.
CREATE TABLE plan_change (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id    BIGINT        NOT NULL REFERENCES plan (id),
    changed_on DATE          NOT NULL,
    amount     DECIMAL(14,2) NOT NULL
);
CREATE INDEX plan_change_plan ON plan_change (plan_id);
