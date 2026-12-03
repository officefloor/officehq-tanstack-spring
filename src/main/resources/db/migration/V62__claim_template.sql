-- The sheet's claim templates: a name (at most once on a sheet; saving it again replaces it), an
-- amount and a note. A claim made from a template copies its amount and note then; later changes
-- to the template leave it.
CREATE TABLE claim_template (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200)   NOT NULL,
    amount   DECIMAL(15, 2) NOT NULL,
    note     VARCHAR(1000)  NOT NULL,
    CONSTRAINT claim_template_once UNIQUE (sheet_id, name)
);
