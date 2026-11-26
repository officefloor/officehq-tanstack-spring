-- A claim's status log: one entry per status it has had, oldest first — the status, the user who
-- gave it, the sheet's today then, and the claim's due as it was computed at that moment (null: n/a).
-- Existing claims have no log: their history was not kept.
CREATE TABLE claim_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255) NOT NULL,
    claim_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    by_user VARCHAR(200) NOT NULL,
    log_date DATE NOT NULL,
    due DECIMAL(14, 2),
    CONSTRAINT fk_claim_log_claim FOREIGN KEY (claim_id) REFERENCES claim(id)
);
CREATE INDEX idx_claim_log_sheet ON claim_log(sheet_id, claim_id, id);
