-- Opening balances: each pasted line adds its amount to a person's carried figure for a period
-- on the sheet. One row per line that went through; a person's opening for a period is the sum.
CREATE TABLE opening_balance (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    amount    DECIMAL(17, 2) NOT NULL
);
CREATE INDEX opening_balance_sheet ON opening_balance (sheet_id);
