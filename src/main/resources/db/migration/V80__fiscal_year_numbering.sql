-- Sheet-wide numbering restarts each fiscal year: the last number a sheet gave out within each
-- fiscal year (FY<yyyy>-<n>). The sheets of a tree share one sequence per fiscal year, so the next
-- number in a year is past the highest any sheet of the tree gave out in it.
CREATE TABLE sheet_fiscal_claim_number (
    sheet_id    VARCHAR(200) NOT NULL REFERENCES sheet (id),
    fiscal_year INTEGER      NOT NULL,
    last_number BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, fiscal_year)
);
