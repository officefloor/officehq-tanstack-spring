-- The sheet's claim templates: a name (trimmed, one row per name), an amount and a note. A claim
-- made from one copies its amount and note at that moment; later saves do not touch those claims.
CREATE TABLE claim_template (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    name      VARCHAR(200)   NOT NULL,
    amount    DECIMAL(15, 2) NOT NULL,
    note      VARCHAR(1000)  NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
