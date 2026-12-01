-- A period number given up when a re-dated claim moves to another period's series: kept so the
-- series never gives it again.
CREATE TABLE claim_number_retired (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255) NOT NULL,
    number_series VARCHAR(255) NOT NULL,
    number_seq BIGINT NOT NULL
);
CREATE INDEX claim_number_retired_series ON claim_number_retired (sheet_id, number_series);
