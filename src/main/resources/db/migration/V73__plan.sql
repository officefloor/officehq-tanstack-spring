-- A person's plans: an amount, a start date, every N days (N at least 1) and an end date. Generating
-- makes a DRAFT claim for each plan date (the start, then every N days) up to the end and the sheet's
-- today; plan_claim records each plan date a claim was made for, so a date is made at most once.
CREATE TABLE plan (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id  BIGINT         NOT NULL,
    amount     DECIMAL(14, 2) NOT NULL,
    start_date DATE           NOT NULL,
    every_days INT            NOT NULL,
    end_date   DATE           NOT NULL,
    CONSTRAINT plan_every CHECK (every_days >= 1),
    CONSTRAINT plan_dates CHECK (end_date >= start_date)
);
CREATE INDEX plan_sheet ON plan (sheet_id);

CREATE TABLE plan_claim (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id   BIGINT NOT NULL REFERENCES plan (id),
    plan_date DATE   NOT NULL,
    claim_id  BIGINT NOT NULL,
    CONSTRAINT plan_claim_unique UNIQUE (plan_id, plan_date)
);
