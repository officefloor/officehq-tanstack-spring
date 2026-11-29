-- A person's plans: an amount, a start date, every N days (N at least 1) and an end date. Generating makes a DRAFT
-- claim for each plan date (the start, then every N days) up to the end and the sheet's today that has none yet.
CREATE TABLE plan (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL,
    amount      DECIMAL(12, 2) NOT NULL,
    start_date  DATE           NOT NULL,
    every_days  INT            NOT NULL,
    end_date    DATE           NOT NULL
);

-- The claims a plan has made: one per plan date, at most once.
CREATE TABLE plan_claim (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id   BIGINT NOT NULL REFERENCES plan (id),
    on_date   DATE   NOT NULL,
    claim_id  BIGINT NOT NULL,
    CONSTRAINT plan_claim_unique UNIQUE (plan_id, on_date)
);
