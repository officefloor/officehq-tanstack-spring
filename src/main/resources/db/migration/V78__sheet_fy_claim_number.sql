-- Sheet-wide claim numbers restart each fiscal year (<FY>-<n>): the last number each sheet gave out in
-- each fiscal year. A tree of sheets shares one sequence per fiscal year: the next is one past the
-- highest any sheet of the tree has given in that year. Numbers given before stay as they were.
CREATE TABLE sheet_fy_claim_number (
    sheet_id    VARCHAR(255) NOT NULL,
    fiscal_year VARCHAR(16)  NOT NULL,
    last_number BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, fiscal_year)
);
