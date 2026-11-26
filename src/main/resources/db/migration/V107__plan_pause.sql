-- A plan's pauses: from paused_on up to (not including) resumed_on its dates are skipped; a pause with
-- no resumed_on is still in force (every date from paused_on on is skipped).
CREATE TABLE plan_pause (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT NOT NULL REFERENCES plan (id),
    paused_on   DATE   NOT NULL,
    resumed_on  DATE
);
CREATE INDEX plan_pause_plan ON plan_pause (plan_id);
