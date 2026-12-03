-- A person's plans: an amount, a start date, an interval of every N days (1 or more) and an end
-- date on or after the start. Generating makes a DRAFT claim for each plan date (the start, then
-- every N days) up to the end and the sheet's today that has none yet; plan_claim records, for
-- each plan date, the claim made for it.
CREATE TABLE plan (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id  BIGINT         NOT NULL REFERENCES person (id),
    amount     DECIMAL(15, 2) NOT NULL,
    start_on   DATE           NOT NULL,
    every_days INT            NOT NULL,
    end_on     DATE           NOT NULL
);
CREATE TABLE plan_claim (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    plan_id  BIGINT       NOT NULL REFERENCES plan (id),
    claim_id BIGINT       NOT NULL REFERENCES claim (id),
    plan_on  DATE         NOT NULL,
    CONSTRAINT plan_claim_once UNIQUE (plan_id, plan_on)
);
