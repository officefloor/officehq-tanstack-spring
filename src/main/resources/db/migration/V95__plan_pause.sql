-- A plan's pauses: paused on a day and resumed on a later (or the same) day, or not yet resumed
-- (resumed_on empty). A plan date on or after paused_on and before resumed_on is skipped for good:
-- generating makes nothing for it and it is left out of the plan's next dates.
CREATE TABLE plan_pause (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    plan_id    BIGINT NOT NULL REFERENCES plan (id),
    paused_on  DATE NOT NULL,
    resumed_on DATE
);
