-- A claim's comments: each kept with the user who wrote it and the sheet's today when it was written,
-- shown oldest first. Never changed once written.
CREATE TABLE claim_comment (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255)  NOT NULL,
    claim_id BIGINT        NOT NULL,
    by_user  VARCHAR(200)  NOT NULL,
    on_date  DATE          NOT NULL,
    text     VARCHAR(1000) NOT NULL
);
CREATE INDEX claim_comment_sheet ON claim_comment (sheet_id, claim_id, id);
CREATE TRIGGER claim_comment_history AFTER INSERT, UPDATE, DELETE ON claim_comment FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
