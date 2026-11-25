-- The sheet's holidays: dates a claim's due-by, fixed at creation, is moved past. Each date once.
CREATE TABLE holiday (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    holiday_date DATE      NOT NULL,
    CONSTRAINT holiday_once UNIQUE (sheet_id, holiday_date)
);
CREATE INDEX holiday_sheet ON holiday (sheet_id);
