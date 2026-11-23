-- The sheet's claim templates: a name (trimmed, once per sheet), an amount and a note. A claim made
-- from one copies its amount and note at that moment.
CREATE TABLE claim_template (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL,
    name VARCHAR(200) NOT NULL,
    amount DECIMAL(14, 2) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
