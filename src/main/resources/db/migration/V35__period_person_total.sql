-- Closing a period also fixes each person's due-total for it (the figures of their claims that
-- count dated inside it), one row per person on the sheet at that moment. Reopening removes them.
-- A person with no row for a closed period (added after it was closed) shows 0.00 for it.
CREATE TABLE period_person_total (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    total     DECIMAL(16, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
