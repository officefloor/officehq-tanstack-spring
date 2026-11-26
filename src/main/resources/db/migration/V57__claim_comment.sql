-- A claim's comments, oldest first: the text, the user who wrote it and the sheet's today when it was written.
CREATE TABLE claim_comment (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(255) NOT NULL,
    claim_id     BIGINT NOT NULL,
    by_user      VARCHAR(200) NOT NULL,
    comment_date DATE NOT NULL,
    text         VARCHAR(2000) NOT NULL,
    CONSTRAINT fk_claim_comment_claim FOREIGN KEY (claim_id) REFERENCES claim(id)
);
CREATE INDEX idx_claim_comment_sheet ON claim_comment(sheet_id, claim_id, id);
