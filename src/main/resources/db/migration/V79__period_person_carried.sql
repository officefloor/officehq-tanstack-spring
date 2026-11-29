-- Closing (or soft-closing) a period fixes, besides each person's due-total for it, the figure carried into it for
-- each person at that moment: one row per person on the sheet then. A person added later has no row (their carried
-- figure is 0.00). Reopening deletes the rows.
CREATE TABLE period_person_carried (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    carried   NUMERIC(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
