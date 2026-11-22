-- The sheet's holidays: dates a claim's due-by, fixed at creation, is moved past. A date is on a
-- sheet's list at most once.
CREATE TABLE holiday (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    holiday_date DATE       NOT NULL,
    CONSTRAINT holiday_unique UNIQUE (sheet_id, holiday_date)
);
