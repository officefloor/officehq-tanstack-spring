-- Closing a period fixes each person's due-total for it too, at that moment, for every person then
-- on the sheet (a person added later has no row and shows 0.00 for it). Reopening removes them.
CREATE TABLE period_person_total (
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL REFERENCES person (id),
    total     DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
