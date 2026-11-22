-- Each person's due-total for a period, fixed when the period was closed (one row per person on
-- the sheet at that moment); removed when the period is reopened. A person with no row for a
-- closed period shows 0.00 for it.
CREATE TABLE period_person_total (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL,
    total     DECIMAL(16, 2) NOT NULL
);
CREATE UNIQUE INDEX period_person_total_uq ON period_person_total (period_id, person_id);
