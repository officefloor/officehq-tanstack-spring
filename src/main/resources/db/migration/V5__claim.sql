-- A person's claims: an amount (0.00 or more, two decimals), a date and a note (may be empty).
-- Listed newest first (by id, descending).
CREATE TABLE claim (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id  BIGINT         NOT NULL REFERENCES person (id),
    amount     DECIMAL(14, 2) NOT NULL,
    claim_date DATE           NOT NULL,
    note       VARCHAR(1000)  NOT NULL DEFAULT '',
    CONSTRAINT claim_amount_check CHECK (amount >= 0)
);
CREATE INDEX claim_sheet_person_idx ON claim (sheet_id, person_id, id);
