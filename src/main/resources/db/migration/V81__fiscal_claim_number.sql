-- Sheet-wide claim numbers restart each fiscal year (<FY>-<n>): the last place each sheet gave out
-- in each fiscal year's series. The sheets of a tree share each year's sequence.
CREATE TABLE sheet_fiscal_number (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL,
    fiscal_year VARCHAR(20) NOT NULL,
    last_number INT NOT NULL
);
CREATE UNIQUE INDEX sheet_fiscal_number_idx ON sheet_fiscal_number (sheet_id, fiscal_year);
