-- A sheet's last rollover, kept so its steward can undo it on the same sheet-today: who made it, on
-- which today, for which old fiscal year, the periods it generated and the opening balances it set.
CREATE TABLE rollover_record (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL,
    made_by   VARCHAR(200) NOT NULL,
    made_on   DATE,
    fy        VARCHAR(20)  NOT NULL,
    CONSTRAINT rollover_record_sheet UNIQUE (sheet_id)
);

CREATE TABLE rollover_record_period (
    record_id BIGINT NOT NULL REFERENCES rollover_record (id) ON DELETE CASCADE,
    period_id BIGINT NOT NULL
);

CREATE TABLE rollover_record_opening (
    record_id BIGINT         NOT NULL REFERENCES rollover_record (id) ON DELETE CASCADE,
    period_id BIGINT         NOT NULL,
    person_id BIGINT         NOT NULL,
    amount    DECIMAL(14, 2) NOT NULL
);
