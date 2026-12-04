-- Closing a period also fixes each person's due-total for it at that moment, one row per person on
-- the sheet then; a person added later has no row (0.00). Reopening removes the rows.
CREATE TABLE period_person_total (
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL,
    total     DECIMAL(15, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
