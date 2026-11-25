-- A person's plans: an amount every N days from a start date to an end date. Generating makes a
-- DRAFT claim for each plan date reached; plan_claim records the dates a plan has made a claim for.
CREATE TABLE plan (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL,
    amount      DECIMAL(14, 2) NOT NULL,
    start_date  DATE           NOT NULL,
    every_days  INT            NOT NULL,
    end_date    DATE           NOT NULL,
    CONSTRAINT plan_every CHECK (every_days >= 1),
    CONSTRAINT plan_dates CHECK (end_date >= start_date)
);
CREATE INDEX plan_sheet ON plan (sheet_id);

CREATE TABLE plan_claim (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id    BIGINT NOT NULL REFERENCES plan (id),
    plan_date  DATE   NOT NULL,
    claim_id   BIGINT NOT NULL,
    CONSTRAINT plan_claim_once UNIQUE (plan_id, plan_date)
);
