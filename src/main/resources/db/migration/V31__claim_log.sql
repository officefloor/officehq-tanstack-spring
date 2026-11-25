-- A claim's status log: one row per status it has had (DRAFT when added, then each change), with
-- who made the change, the sheet's today then, and the claim's due as computed at that moment
-- ('n/a' when it had none). Claims added before this have no log.
CREATE TABLE claim_log (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    claim_id  BIGINT       NOT NULL REFERENCES claim (id),
    status    VARCHAR(20)  NOT NULL,
    by_user   VARCHAR(100) NOT NULL,
    on_date   DATE         NOT NULL,
    due       VARCHAR(40)  NOT NULL
);
CREATE INDEX claim_log_sheet ON claim_log (sheet_id, id);
CREATE INDEX claim_log_claim ON claim_log (claim_id, id);
