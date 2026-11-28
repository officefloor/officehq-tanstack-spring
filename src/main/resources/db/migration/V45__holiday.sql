-- A sheet's holidays: one date each, at most once on a sheet. A claim's due-by, fixed when it is created, is moved
-- past the holidays on the sheet then.
CREATE TABLE holiday (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(200) NOT NULL REFERENCES sheet (id),
    holiday_date DATE         NOT NULL,
    CONSTRAINT holiday_date_unique UNIQUE (sheet_id, holiday_date)
);
