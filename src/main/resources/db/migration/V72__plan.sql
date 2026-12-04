-- A person's plans: an amount, a start date, every N days (at least 1) and an end date (not before
-- the start). Generating makes a DRAFT claim for each plan date up to the end and the sheet's today
-- that has none yet; plan_claim records the dates a plan has made a claim for (one per date), so a
-- date the claim form refused is tried again next time. Plans are not journalled: the as-of view
-- shows them as they are now.
CREATE TABLE plan (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    amount      DECIMAL(15, 2) NOT NULL,
    start_date  DATE           NOT NULL,
    every_days  INT            NOT NULL,
    end_date    DATE           NOT NULL,
    CONSTRAINT plan_every_positive CHECK (every_days >= 1),
    CONSTRAINT plan_end_after_start CHECK (end_date >= start_date)
);

CREATE TABLE plan_claim (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id    BIGINT NOT NULL REFERENCES plan (id) ON DELETE CASCADE,
    claim_date DATE   NOT NULL,
    claim_id   BIGINT NOT NULL,
    CONSTRAINT plan_claim_unique UNIQUE (plan_id, claim_date)
);
