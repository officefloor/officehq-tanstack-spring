-- A sheet's last rollover, kept so its steward may undo it on the same sheet-today: who made it,
-- on which sheet-today, the fiscal year it rolled over, the periods it generated and the opening
-- balances it set (each person's amount added to the period's opening); all null once undone.
-- Also the fiscal years rolled over (and not undone): a year's balances are carried only once.
CREATE TABLE last_rollover (
    sheet_id     VARCHAR(200) NOT NULL PRIMARY KEY REFERENCES sheet (id),
    made_by      VARCHAR(200),
    made_on      DATE,
    fiscal_year  INT,
    opening_period_id BIGINT
);
CREATE TABLE last_rollover_period (
    sheet_id  VARCHAR(200) NOT NULL REFERENCES last_rollover (sheet_id),
    period_id BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, period_id)
);
CREATE TABLE last_rollover_opening (
    sheet_id  VARCHAR(200)   NOT NULL REFERENCES last_rollover (sheet_id),
    person_id BIGINT         NOT NULL,
    amount    DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (sheet_id, person_id)
);
CREATE TABLE last_rollover_year (
    sheet_id    VARCHAR(200) NOT NULL REFERENCES last_rollover (sheet_id),
    fiscal_year INT          NOT NULL,
    PRIMARY KEY (sheet_id, fiscal_year)
);
