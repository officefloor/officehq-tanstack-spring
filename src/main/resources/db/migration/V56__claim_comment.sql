-- A claim's comments, in the order of their ids: the text (trimmed, never blank), the user who
-- wrote it and the sheet's today when it was written.
CREATE TABLE claim_comment (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT        NOT NULL REFERENCES claim (id),
    written_by VARCHAR(100)  NOT NULL,
    written_on DATE          NOT NULL,
    text       VARCHAR(1000) NOT NULL
);
CREATE INDEX claim_comment_sheet ON claim_comment (sheet_id, claim_id, id);
