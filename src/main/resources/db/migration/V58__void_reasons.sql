-- The sheet's void reasons: while the list is not empty, a claim is voided with one of them. Each reason once.
CREATE TABLE void_reason (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    reason    VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_once UNIQUE (sheet_id, reason)
);
CREATE INDEX void_reason_sheet ON void_reason (sheet_id);

-- The reason a VOID claim was voided with; none when voided without one.
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
