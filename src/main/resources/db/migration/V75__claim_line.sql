-- A DRAFT claim's lines, in the order they were added: a label, a quantity (a whole number, at least 1)
-- and a unit amount (two decimals). A claim with lines has the quantities times the unit amounts as its amount.
CREATE TABLE claim_line (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(255) NOT NULL,
    claim_id  BIGINT NOT NULL,
    label     VARCHAR(200) NOT NULL,
    qty       INT NOT NULL,
    unit      DECIMAL(14, 2) NOT NULL,
    CONSTRAINT fk_claim_line_claim FOREIGN KEY (claim_id) REFERENCES claim(id)
);
CREATE INDEX idx_claim_line_sheet ON claim_line(sheet_id, claim_id, id);
