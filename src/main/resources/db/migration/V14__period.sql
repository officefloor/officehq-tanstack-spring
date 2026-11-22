-- A period of the sheet: a name unique on the sheet, and a from and to date, both inclusive. No two
-- periods of a sheet overlap (the service refuses one that would). A claim belongs to the period
-- whose dates contain its date, or to none.
CREATE TABLE period (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(100) NOT NULL,
    from_date DATE         NOT NULL,
    to_date   DATE         NOT NULL,
    CONSTRAINT period_dates_check CHECK (from_date <= to_date)
);
CREATE UNIQUE INDEX period_sheet_name_uq ON period (sheet_id, name);
