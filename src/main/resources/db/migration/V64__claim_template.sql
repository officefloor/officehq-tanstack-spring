-- The sheet's claim templates: a name, an amount and a note a claim can be added from. A name is
-- stored with its surrounding spaces removed and is on a sheet at most once; saving it again
-- replaces the template's amount and note.
CREATE TABLE claim_template (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    name     VARCHAR(100)   NOT NULL,
    amount   DECIMAL(14, 2) NOT NULL,
    note     VARCHAR(1000)  NOT NULL,
    CONSTRAINT claim_template_unique UNIQUE (sheet_id, name)
);
