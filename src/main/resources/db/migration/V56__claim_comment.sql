-- A claim's comments, oldest first (by id): the text, the user who wrote it and the sheet's today
-- when it was written.
CREATE TABLE claim_comment (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)  NOT NULL,
    claim_id    BIGINT        NOT NULL REFERENCES claim (id),
    written_by  VARCHAR(255)  NOT NULL,
    written_on  DATE          NOT NULL,
    text        VARCHAR(4000) NOT NULL
);
CREATE INDEX claim_comment_sheet ON claim_comment (sheet_id, claim_id, id);
