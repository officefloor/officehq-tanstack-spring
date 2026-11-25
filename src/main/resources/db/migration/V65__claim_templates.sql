-- The sheet's claim templates: a name (once per sheet), an amount and a note. A claim made from one
-- copies its amount and note at that moment; later changes to the template leave it as it is.
CREATE TABLE claim_template (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(100) NOT NULL,
    amount    DECIMAL(14, 2) NOT NULL,
    note      VARCHAR(500) NOT NULL,
    CONSTRAINT claim_template_once UNIQUE (sheet_id, name)
);
CREATE INDEX claim_template_sheet ON claim_template (sheet_id);
