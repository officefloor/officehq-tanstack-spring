-- A claim's status log: one entry per status it has had, written when it took that status, with who
-- made the change, the sheet's today then and the claim's due as computed at that moment ('n/a' when none).
CREATE TABLE claim_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255) NOT NULL,
    claim_id BIGINT NOT NULL,
    status VARCHAR(10) NOT NULL,
    by_user VARCHAR(200) NOT NULL,
    on_date DATE NOT NULL,
    due VARCHAR(40) NOT NULL
);
CREATE INDEX claim_log_sheet ON claim_log (sheet_id, claim_id, id);
