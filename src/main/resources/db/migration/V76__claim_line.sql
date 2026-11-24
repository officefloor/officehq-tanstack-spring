-- A DRAFT claim's lines, in the order of their ids: a label, a whole quantity of at least 1 and a
-- unit amount with two decimals. A claim with lines has the sum of quantity times unit as its amount.
CREATE TABLE claim_line (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    claim_id BIGINT         NOT NULL REFERENCES claim (id),
    label    VARCHAR(200)   NOT NULL,
    qty      INT            NOT NULL,
    unit     DECIMAL(14, 2) NOT NULL
);
CREATE INDEX claim_line_sheet ON claim_line (sheet_id, claim_id, id);
