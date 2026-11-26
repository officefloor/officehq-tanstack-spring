-- A sheet's list of void reasons: each a trimmed text, at most once per sheet. While the list is not
-- empty, voiding a claim needs one of them.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with, when one was given.
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
