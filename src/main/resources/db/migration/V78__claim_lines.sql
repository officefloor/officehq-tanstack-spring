-- A DRAFT claim's lines: one row per line, in the order added, each a label, a whole quantity (at
-- least 1) and a unit amount (two decimals). A claim with lines has their quantities times unit
-- amounts added up as its amount.
CREATE TABLE claim_line (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    claim_id  BIGINT         NOT NULL REFERENCES claim (id),
    label     VARCHAR(200)   NOT NULL,
    qty       INT            NOT NULL,
    unit      DECIMAL(14, 2) NOT NULL
);
CREATE INDEX claim_line_sheet ON claim_line (sheet_id, id);
CREATE INDEX claim_line_claim ON claim_line (claim_id, id);
