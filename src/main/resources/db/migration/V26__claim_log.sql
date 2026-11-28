-- A claim's status log: one entry per status it has had (DRAFT when added, then each change), oldest first (by id),
-- with who made the change, the sheet's today then, and the claim's due as computed at that moment (NULL when n/a).
-- Existing claims start with no entries.
CREATE TABLE claim_log (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    claim_id  BIGINT         NOT NULL REFERENCES claim (id),
    status    VARCHAR(10)    NOT NULL,
    by_user   VARCHAR(200)   NOT NULL,
    on_date   DATE           NOT NULL,
    due       NUMERIC(14, 2)
);
CREATE INDEX claim_log_sheet ON claim_log (sheet_id, claim_id, id);
