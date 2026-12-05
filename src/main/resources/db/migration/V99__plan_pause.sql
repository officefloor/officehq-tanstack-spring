-- A plan's pauses: paused on a day, and resumed on a later (or the same) day, or still paused when
-- resumed_on is null. A plan date on or after paused_on and before resumed_on is skipped, not
-- postponed: generate makes nothing for it and the plan's next dates leave it out.
CREATE TABLE plan_pause (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT NOT NULL REFERENCES plan (id) ON DELETE CASCADE,
    paused_on   DATE   NOT NULL,
    resumed_on  DATE,
    CONSTRAINT plan_pause_resumed_after CHECK (resumed_on IS NULL OR resumed_on >= paused_on)
);
