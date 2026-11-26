-- A plan's amount changes: from changed_on the plan's claims are generated with the new amount (the
-- plan's own amount is the latest); claims already generated keep theirs.
CREATE TABLE plan_change (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT        NOT NULL REFERENCES plan (id),
    changed_on  DATE          NOT NULL,
    amount      DECIMAL(14,2) NOT NULL
);
CREATE INDEX plan_change_plan ON plan_change (plan_id);
