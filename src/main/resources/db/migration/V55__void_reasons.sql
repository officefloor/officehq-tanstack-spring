-- A sheet's void reasons: each (trimmed) reason at most once per sheet. While a sheet has any, a
-- claim is voided only with one of them, which the claim keeps.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with; none when voided without one (or not voided).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
