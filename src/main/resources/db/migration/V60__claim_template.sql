-- The sheet's claim templates: a name (trimmed, at most once per sheet), an amount (two decimals, not
-- negative) and a note (may be empty). Saving a name again replaces its amount and note. A claim made
-- from a template copies them at that moment; it keeps no link to the template.
CREATE TABLE claim_template (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    amount   DECIMAL(19, 2) NOT NULL,
    note     VARCHAR(1000) NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
