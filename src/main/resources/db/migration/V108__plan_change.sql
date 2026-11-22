-- A plan's amount changes, oldest first by id: the day it was changed (the sheet's today then) and
-- the new amount. The plan's own amount is the one now in force; claims generated before a change
-- keep the amount they were made with.
CREATE TABLE plan_change (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT         NOT NULL REFERENCES plan (id),
    changed_on  DATE           NOT NULL,
    amount      DECIMAL(14, 2) NOT NULL
);
CREATE INDEX plan_change_plan_idx ON plan_change (plan_id, id);
