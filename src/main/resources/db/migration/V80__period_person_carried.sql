-- Closing (or soft-closing) a period fixes each person's carried figure for it too, at that moment,
-- for every person then on the sheet (a person added later has no row and shows 0.00). Reopening
-- removes them: the carried figures are live again.
CREATE TABLE period_person_carried (
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL REFERENCES person (id),
    carried   DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
