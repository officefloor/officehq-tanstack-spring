-- A sheet's claim templates: a (trimmed) name, at most once per sheet, with the amount and note a
-- claim made from it takes. Saving a name again replaces its amount and note; claims already made
-- from it keep their own copies.
CREATE TABLE claim_template (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    amount   DECIMAL(14, 2) NOT NULL,
    note     VARCHAR(1000) NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
