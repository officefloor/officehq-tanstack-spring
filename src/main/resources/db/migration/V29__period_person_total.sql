-- Closing a period fixes, besides its own due-total, each person's due-total for it at that moment: one row per
-- person on the sheet then. A person added later has no row (their figure is 0.00). Reopening deletes the rows.
CREATE TABLE period_person_total (
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL,
    total     NUMERIC(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
