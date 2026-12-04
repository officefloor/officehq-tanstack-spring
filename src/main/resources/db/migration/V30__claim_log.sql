-- Each status a claim has had, oldest first: the status, who moved it there, the sheet's today then,
-- and the claim's due as computed at that moment (two decimals, or n/a).
CREATE TABLE claim_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT       NOT NULL REFERENCES claim (id),
    status     VARCHAR(10)  NOT NULL,
    changed_by VARCHAR(100) NOT NULL,
    changed_on DATE         NOT NULL,
    due        VARCHAR(20)  NOT NULL
);
CREATE INDEX claim_log_claim ON claim_log (sheet_id, claim_id, id);
