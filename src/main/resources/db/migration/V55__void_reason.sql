-- The sheet's void reasons: each text at most once on a sheet. While a sheet has any, voiding a
-- claim needs one of them.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(1000) NOT NULL,
    CONSTRAINT void_reason_once UNIQUE (sheet_id, reason)
);
-- The reason a claim was voided with; null when none was given (or it is not voided).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(1000);
