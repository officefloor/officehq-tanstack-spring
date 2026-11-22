-- Opening balances pasted onto a sheet: each adds its amount to a person's carried figure for a
-- period (live while the period is open; a closed period keeps the figure fixed when it closed).
CREATE TABLE opening_balance (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100)   NOT NULL,
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    amount    DECIMAL(16, 2) NOT NULL
);
CREATE INDEX opening_balance_sheet ON opening_balance (sheet_id);
