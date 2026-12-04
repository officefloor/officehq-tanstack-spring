-- A per-period number a claim gave up when it was re-dated into another period: kept so that the
-- number is never given again (the next number of a sequence counts these as taken).
CREATE TABLE claim_number_retired (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(100) NOT NULL REFERENCES sheet (id),
    number_seq   VARCHAR(40)  NOT NULL,
    number_seq_n BIGINT       NOT NULL
);
CREATE INDEX claim_number_retired_seq ON claim_number_retired (sheet_id, number_seq);
