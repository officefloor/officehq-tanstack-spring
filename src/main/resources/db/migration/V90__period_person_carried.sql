-- Each person's carried figure for a closed or soft-closed period, fixed at the moment it was
-- closed (one row per person on the sheet then), as their due-total for it is. Removed when the
-- period is reopened; a person added after the close has no row and shows 0.00 carried.
CREATE TABLE period_person_carried (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    carried   DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
