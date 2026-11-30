-- A person's plans: an amount, a start date, every N days (1 or more) and an end date. Generating makes
-- a DRAFT claim for each plan date (the start, then every N days) up to the end and the sheet's today.
CREATE TABLE plan (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL REFERENCES person (id),
    amount      DECIMAL(17, 2) NOT NULL,
    start_date  DATE           NOT NULL,
    every_days  INT            NOT NULL,
    end_date    DATE           NOT NULL
);
CREATE INDEX plan_sheet ON plan (sheet_id);
CREATE TRIGGER plan_history AFTER INSERT, UPDATE, DELETE ON plan FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';

-- The claims a plan has made: one per plan date at most.
CREATE TABLE plan_claim (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    plan_id   BIGINT       NOT NULL REFERENCES plan (id),
    on_date   DATE         NOT NULL,
    claim_id  BIGINT       NOT NULL REFERENCES claim (id),
    CONSTRAINT plan_claim_once UNIQUE (plan_id, on_date)
);
CREATE TRIGGER plan_claim_history AFTER INSERT, UPDATE, DELETE ON plan_claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
