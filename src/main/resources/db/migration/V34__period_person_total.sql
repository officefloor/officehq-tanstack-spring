-- Each person's due-total for a period, fixed when the period was closed (one row per person on
-- the sheet then); removed when the period is reopened. A person with no row shows 0.00.
CREATE TABLE period_person_total (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT        NOT NULL REFERENCES period (id),
    person_id BIGINT        NOT NULL REFERENCES person (id),
    total     DECIMAL(17, 2) NOT NULL,
    CONSTRAINT period_person_total_once UNIQUE (period_id, person_id)
);
