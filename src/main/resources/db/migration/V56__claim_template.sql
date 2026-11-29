-- A sheet's claim templates: a name (trimmed, on the sheet at most once), an amount and a note. Saving a name
-- again replaces that template; a claim made from one copies its amount and note at that moment.
CREATE TABLE claim_template (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200)   NOT NULL,
    amount   DECIMAL(12, 2) NOT NULL,
    note     VARCHAR(1000)  NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
