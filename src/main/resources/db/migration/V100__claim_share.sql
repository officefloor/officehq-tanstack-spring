-- A claim's shares: other people on the sheet each holding a percent (two decimals, more than 0.00)
-- of the claim's due; the shares of a claim add up to at most 100.00. Listed in the order added (by id).
CREATE TABLE claim_share (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT         NOT NULL,
    person_id  BIGINT         NOT NULL,
    pct        DECIMAL(5, 2)  NOT NULL
);
CREATE INDEX claim_share_sheet ON claim_share (sheet_id, claim_id, id);
