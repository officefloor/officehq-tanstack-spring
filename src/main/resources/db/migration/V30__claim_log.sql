-- A claim's status log: one entry per status it has had, oldest first (by id) — the status, the
-- user who made the change, the sheet's today then, and the claim's due as computed at that
-- moment (null when it was n/a). Claims added before this change have no entries.
CREATE TABLE claim_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(200)   NOT NULL,
    claim_id   BIGINT         NOT NULL REFERENCES claim (id),
    status     VARCHAR(20)    NOT NULL,
    changed_by VARCHAR(255)   NOT NULL,
    changed_on DATE           NOT NULL,
    due        DECIMAL(17, 2)
);
CREATE INDEX claim_log_sheet ON claim_log (sheet_id, claim_id, id);
