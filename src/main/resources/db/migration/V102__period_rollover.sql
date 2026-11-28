-- The last rollover made on a sheet, kept so it can be undone on the same sheet-today by whoever made
-- it: the fiscal year it rolled over, who made it and on which sheet-today, the periods it generated
-- and the opening balances it added (to the period it set them on).
CREATE TABLE period_rollover (
    sheet_id          VARCHAR(100) NOT NULL PRIMARY KEY,
    fy                INT          NOT NULL,
    made_by           VARCHAR(100) NOT NULL,
    made_on           DATE         NOT NULL,
    opening_period_id BIGINT,
    undone            BOOLEAN      DEFAULT FALSE NOT NULL
);

CREATE TABLE period_rollover_period (
    sheet_id  VARCHAR(100) NOT NULL REFERENCES period_rollover (sheet_id),
    period_id BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, period_id)
);

CREATE TABLE period_rollover_opening (
    sheet_id  VARCHAR(100)   NOT NULL REFERENCES period_rollover (sheet_id),
    person_id BIGINT         NOT NULL,
    amount    DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (sheet_id, person_id)
);

-- The fiscal years rolled over on the sheet (an undone rollover's year taken off): a year already
-- rolled over carries no opening balances when rolled over again.
CREATE TABLE period_rollover_year (
    sheet_id VARCHAR(100) NOT NULL REFERENCES period_rollover (sheet_id),
    fy       INT          NOT NULL,
    PRIMARY KEY (sheet_id, fy)
);
