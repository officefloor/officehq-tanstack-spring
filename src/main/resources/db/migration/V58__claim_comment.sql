-- A claim's comments, oldest first: the text, who wrote it and the sheet's today when it was written.
CREATE TABLE claim_comment (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT        NOT NULL REFERENCES claim (id),
    text       VARCHAR(1000) NOT NULL,
    written_by VARCHAR(200)  NOT NULL,
    written_on DATE          NOT NULL
);
CREATE INDEX claim_comment_claim ON claim_comment (sheet_id, claim_id, id);
