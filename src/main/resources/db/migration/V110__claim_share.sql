-- A claim's shares, in the order they were given: another person on the sheet holds a part (a percent,
-- two decimals, more than 0.00) of the claim's due.
CREATE TABLE claim_share (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(255) NOT NULL,
    claim_id  BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    share     DECIMAL(5, 2) NOT NULL,
    CONSTRAINT fk_claim_share_claim FOREIGN KEY (claim_id) REFERENCES claim(id)
);
CREATE INDEX idx_claim_share_sheet ON claim_share(sheet_id, claim_id, id);
