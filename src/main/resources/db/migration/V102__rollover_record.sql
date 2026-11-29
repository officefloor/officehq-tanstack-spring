-- The last rollover of each sheet, kept so the steward who made it can undo it on the same sheet-today: who made it,
-- the sheet's today then, the old fiscal year (FY<yyyy>), the periods it generated and the opening balances it set.
CREATE TABLE rollover_record (
    sheet_id  VARCHAR(200) NOT NULL PRIMARY KEY,
    made_by   VARCHAR(200) NOT NULL,
    made_on   DATE         NOT NULL,
    fy        VARCHAR(20)  NOT NULL
);

CREATE TABLE rollover_record_period (
    sheet_id  VARCHAR(200) NOT NULL REFERENCES rollover_record (sheet_id),
    period_id BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, period_id)
);

CREATE TABLE rollover_record_opening (
    sheet_id  VARCHAR(200)   NOT NULL REFERENCES rollover_record (sheet_id),
    period_id BIGINT         NOT NULL,
    person_id BIGINT         NOT NULL,
    amount    NUMERIC(14, 2) NOT NULL,
    PRIMARY KEY (sheet_id, period_id, person_id)
);
