-- A plan's amount changes, oldest first: each the sheet's today it was changed on and the new
-- amount. The plan's own amount is the latest; claims already generated keep the amount they had.
CREATE TABLE plan_change (
    plan_id    BIGINT         NOT NULL REFERENCES plan (id),
    changed_on DATE           NOT NULL,
    amount     NUMERIC(15, 2) NOT NULL
);
CREATE INDEX plan_change_plan ON plan_change (plan_id);
