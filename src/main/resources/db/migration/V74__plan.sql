-- A person's plan: a DRAFT claim of the amount on the start date and every `every_days` days
-- after it, up to the end date, made by the sheet's generate button.
CREATE TABLE plan (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL,
    person_id BIGINT NOT NULL,
    amount DECIMAL(14, 2) NOT NULL,
    start_date DATE NOT NULL,
    every_days INT NOT NULL,
    end_date DATE NOT NULL,
    created_by VARCHAR(200) NOT NULL
);
CREATE INDEX plan_sheet ON plan (sheet_id);

-- The claim a plan made for one of its dates: a plan date has at most one.
CREATE TABLE plan_claim (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL,
    plan_id BIGINT NOT NULL REFERENCES plan (id),
    plan_date DATE NOT NULL,
    claim_id BIGINT NOT NULL,
    CONSTRAINT plan_claim_unique UNIQUE (plan_id, plan_date)
);
CREATE INDEX plan_claim_sheet ON plan_claim (sheet_id);
