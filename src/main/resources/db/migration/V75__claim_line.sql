-- A draft claim's lines, in the order added (by id): a label, a whole quantity of at least 1 and a
-- unit amount with two decimals. A claim with lines has the sum of quantity times unit amount as its amount.
CREATE TABLE claim_line (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL,
    claim_id    BIGINT         NOT NULL REFERENCES claim (id),
    label       VARCHAR(4000)  NOT NULL,
    qty         INT            NOT NULL,
    unit_amount DECIMAL(19, 2) NOT NULL
);
CREATE INDEX claim_line_sheet ON claim_line (sheet_id, claim_id, id);
