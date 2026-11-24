-- A claim's status log: one entry per status the claim has had (DRAFT when added, then each
-- change), in the order of their ids; who made the change, the sheet's today then, and the claim's
-- due as it was computed at that moment (empty when it was n/a).
CREATE TABLE claim_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT       NOT NULL REFERENCES claim (id),
    status     VARCHAR(20)  NOT NULL,
    changed_by VARCHAR(100) NOT NULL,
    changed_on DATE         NOT NULL,
    due        DECIMAL(14, 2)
);
CREATE INDEX claim_log_sheet ON claim_log (sheet_id, claim_id, id);
