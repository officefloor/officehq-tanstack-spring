-- A sheet's claim templates: a trimmed name (at most once per sheet), an amount and a note. A claim
-- made from a template copies its amount and note, so a later change to the template leaves it as it was.
CREATE TABLE claim_template (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200)   NOT NULL,
    amount   DECIMAL(14, 2) NOT NULL,
    note     VARCHAR(2000)  NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
