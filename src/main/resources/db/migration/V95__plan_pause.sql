-- A plan's pauses: paused on a day and, once resumed, resumed on a day. A plan date on or after the day it was paused
-- and before the day it was resumed (or any day, while not resumed) is skipped. At most one pause of a plan is open.
CREATE TABLE plan_pause (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT NOT NULL REFERENCES plan (id),
    paused_on   DATE   NOT NULL,
    resumed_on  DATE
);
