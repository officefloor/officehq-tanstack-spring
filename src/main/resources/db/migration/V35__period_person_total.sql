-- Each person's due-total for a closed period, fixed at the moment the period was closed (one row
-- per person on the sheet then). Removed when the period is reopened; a person added after the
-- close has no row and shows 0.00 for the period.
CREATE TABLE period_person_total (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    total     DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
