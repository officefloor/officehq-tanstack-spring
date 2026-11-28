-- A person's plans: an amount (two decimals, not negative), a start date, every N days (at least 1)
-- and an end date (not before the start). Generating makes a DRAFT claim for each plan date (the start,
-- then every N days) up to the end and the sheet's today. person_id carries no reference: a plan whose
-- person has left the sheet (merged, transferred) makes nothing.
CREATE TABLE plan (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT NOT NULL,
    amount     DECIMAL(19, 2) NOT NULL,
    start_date DATE NOT NULL,
    every_days INT NOT NULL,
    end_date   DATE NOT NULL
);

-- Each plan date a plan has made its claim for: that date is not made again.
CREATE TABLE plan_date (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    plan_id  BIGINT NOT NULL REFERENCES plan (id),
    on_date  DATE NOT NULL,
    claim_id BIGINT NOT NULL,
    CONSTRAINT plan_date_unique UNIQUE (plan_id, on_date)
);
