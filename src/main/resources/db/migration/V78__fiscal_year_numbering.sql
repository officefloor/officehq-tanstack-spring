-- Sheet-wide numbering restarts each fiscal year: a claim opened from now on is numbered <FY>-<n>,
-- from 1 within the fiscal year (FYyyyy) of its due-by date, the sequence shared by the sheets of a
-- tree. The last number each sheet gave out in each fiscal year. Numbers already given stay.
CREATE TABLE sheet_fiscal_number (
    sheet_id    VARCHAR(100) NOT NULL REFERENCES sheet (id),
    fiscal_year VARCHAR(20)  NOT NULL,
    last_number BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, fiscal_year)
);
