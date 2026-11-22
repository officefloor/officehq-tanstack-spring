-- A claim's shares: another person on the sheet holding a percent (two decimals, above 0.00) of the
-- claim's due. A claim's shares add up to at most 100.00; each holder holds at most one share of it.
CREATE TABLE claim_share (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL,
    claim_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    share DECIMAL(5, 2) NOT NULL,
    CONSTRAINT uq_claim_share UNIQUE (claim_id, person_id)
);
CREATE INDEX ix_claim_share_sheet ON claim_share (sheet_id);
