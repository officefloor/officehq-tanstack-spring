-- A place in a period's numbering series that a claim gave up as it was re-dated into another
-- period: the series never gives that place out again.
CREATE TABLE claim_number_retired (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL,
    number_series VARCHAR(40) NOT NULL,
    number_seq INT NOT NULL
);
CREATE INDEX claim_number_retired_idx ON claim_number_retired (sheet_id, number_series);
