-- A claim's status log: one entry per status it has had, oldest first, with who made the change, the
-- sheet's today then, and the claim's due as it stood just after the change (null when n/a).
CREATE TABLE claim_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT         NOT NULL REFERENCES claim (id),
    status     VARCHAR(10)    NOT NULL,
    changed_by VARCHAR(200)   NOT NULL,
    changed_on DATE           NOT NULL,
    due        DECIMAL(14, 2)
);
CREATE INDEX claim_log_claim ON claim_log (sheet_id, claim_id, id);
