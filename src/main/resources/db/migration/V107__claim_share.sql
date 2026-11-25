-- The people a claim is shared with, in the order they were added: each holds a share percent
-- (two decimals, above 0.00) of the claim's due; the shares of a claim total at most 100.00.
CREATE TABLE claim_share (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    claim_id  BIGINT        NOT NULL REFERENCES claim (id),
    person_id BIGINT        NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2) NOT NULL,
    CONSTRAINT claim_share_once UNIQUE (claim_id, person_id)
);
CREATE INDEX claim_share_sheet ON claim_share (sheet_id, claim_id, id);
