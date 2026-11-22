-- A plan's pauses: paused on a day (the sheet's today then) and resumed on a later or the same day
-- (null while still paused). A plan date on or after the pause day and before the resume day is
-- skipped. A plan has at most one pause without a resume day.
CREATE TABLE plan_pause (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT NOT NULL REFERENCES plan (id),
    paused_on   DATE   NOT NULL,
    resumed_on  DATE,
    CONSTRAINT plan_pause_dates_check CHECK (resumed_on IS NULL OR resumed_on >= paused_on)
);
CREATE INDEX plan_pause_plan_idx ON plan_pause (plan_id, id);
