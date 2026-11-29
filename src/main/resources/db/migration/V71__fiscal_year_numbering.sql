-- Sheet-wide claim numbers restart each fiscal year: the last number a sheet gave out within each fiscal year
-- (FY<yyyy>, by the year its first day falls in). The sequence of a fiscal year is shared across a sheet's tree:
-- the next number is one after the last given in that fiscal year on any sheet of the tree.
CREATE TABLE sheet_fy_claim_number (
    sheet_id    VARCHAR(200) NOT NULL,
    fiscal_year INT          NOT NULL,
    last_number INT          NOT NULL,
    PRIMARY KEY (sheet_id, fiscal_year)
);
