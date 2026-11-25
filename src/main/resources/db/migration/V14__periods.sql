-- The sheet's periods: a name (unique on the sheet, ignoring case; stored trimmed) and a from and
-- to date, both inclusive, from on or before to. No two periods on a sheet overlap (checked by the
-- service, under the sheet's lock). A claim belongs to the period whose dates contain its date.
CREATE TABLE period (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(100) NOT NULL,
    name_key  VARCHAR(100) GENERATED ALWAYS AS (LOWER(name)),
    from_date DATE         NOT NULL,
    to_date   DATE         NOT NULL,
    CONSTRAINT period_dates CHECK (from_date <= to_date),
    CONSTRAINT period_sheet_name_unique UNIQUE (sheet_id, name_key)
);
