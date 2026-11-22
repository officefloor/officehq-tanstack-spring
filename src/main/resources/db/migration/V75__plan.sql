-- A person's plans: an amount (0.00 or more, two decimals) claimed every N days (N at least 1) from
-- a start date up to an end date (on or after the start).
CREATE TABLE plan (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL,
    amount      DECIMAL(14, 2) NOT NULL,
    start_date  DATE           NOT NULL,
    every_days  INT            NOT NULL,
    end_date    DATE           NOT NULL,
    CONSTRAINT plan_amount_check CHECK (amount >= 0),
    CONSTRAINT plan_every_check CHECK (every_days >= 1),
    CONSTRAINT plan_dates_check CHECK (end_date >= start_date)
);
CREATE INDEX plan_sheet_idx ON plan (sheet_id, id);

-- The plan dates a plan has made its claim for: each at most once.
CREATE TABLE plan_made (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id   BIGINT NOT NULL REFERENCES plan (id),
    on_date   DATE   NOT NULL,
    claim_id  BIGINT NOT NULL,
    CONSTRAINT plan_made_unique UNIQUE (plan_id, on_date)
);
