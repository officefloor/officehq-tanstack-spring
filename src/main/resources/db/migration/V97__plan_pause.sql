-- A plan's pauses: each from the sheet's today it was paused on up to (not including) the day it
-- was resumed on, open (resumed_on null) while the plan is still paused. A plan date inside a pause
-- is skipped: generating makes nothing for it and it is not among the plan's next dates.
CREATE TABLE plan_pause (
    plan_id    BIGINT NOT NULL REFERENCES plan (id),
    paused_on  DATE   NOT NULL,
    resumed_on DATE   NULL
);
CREATE INDEX plan_pause_plan ON plan_pause (plan_id);
