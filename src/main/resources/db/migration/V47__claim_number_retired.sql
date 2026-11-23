-- Period numbers a claim gave up when it was re-dated into another period: such a number is never
-- given out again, so the next number of a series is past both the claims' numbers and these.
CREATE TABLE claim_number_retired (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200) NOT NULL REFERENCES sheet (id),
    number_series VARCHAR(200) NOT NULL,
    number_seq    BIGINT       NOT NULL
);
CREATE INDEX claim_number_retired_series ON claim_number_retired (sheet_id, number_series);
