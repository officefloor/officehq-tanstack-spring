-- Each person's due-total for a period, fixed when the period was closed (one row per person on
-- the sheet at that moment); removed again when the period is reopened. A person added after the
-- close has no row and shows 0.00 for the closed period.
CREATE TABLE period_person_total (
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL,
    total     DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
