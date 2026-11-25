-- Sheet-wide claim numbers restart each fiscal year: a claim opened from now on is numbered
-- FY<yyyy>-<n>, from 1 within the fiscal year of its due-by, the sequence shared across the
-- sheet's tree. The last number given out on a sheet in each fiscal year (none before the first);
-- the tree's next is one after the greatest any of its sheets holds. Numbers already given stay.
CREATE TABLE claim_number_counter (
    sheet_id    VARCHAR(100) NOT NULL REFERENCES sheet (id),
    fiscal_year INT          NOT NULL,
    last_number BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, fiscal_year)
);
