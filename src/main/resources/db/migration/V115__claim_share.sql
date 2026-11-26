-- A claim shared with other people on the sheet: one row per holder, in the order shared, each
-- holding a share percent (two decimals, above 0.00; a claim's shares add up to at most 100.00) of
-- the claim's due. A holder's due-total counts their part; the claim's own person's counts the rest.
CREATE TABLE claim_share (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    claim_id  BIGINT         NOT NULL REFERENCES claim (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2)  NOT NULL
);
CREATE INDEX claim_share_sheet ON claim_share (sheet_id, id);
CREATE INDEX claim_share_claim ON claim_share (claim_id, id);
