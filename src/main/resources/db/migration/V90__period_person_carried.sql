-- Closing or soft-closing a period also fixes each person's carried figure for it (what was carried
-- into it from earlier periods), one row per person on the sheet at that moment. Reopening removes
-- them. A person with no row for a fixed period (added after it was fixed) shows 0.00 for it.
CREATE TABLE period_person_carried (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    carried   DECIMAL(16, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
