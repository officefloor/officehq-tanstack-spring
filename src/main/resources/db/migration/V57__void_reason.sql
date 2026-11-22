-- The sheet's void reasons: while the list is not empty a void must name one of them. A reason is on
-- a sheet's list at most once.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(100) NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with; null when voided without one (or not void).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(100);
