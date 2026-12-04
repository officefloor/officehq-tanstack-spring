-- The comments on each claim, oldest first: the text, who wrote it and the sheet's today then.
CREATE TABLE claim_comment (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    claim_id   BIGINT        NOT NULL REFERENCES claim (id),
    text       VARCHAR(1000) NOT NULL,
    written_by VARCHAR(100)  NOT NULL,
    written_on DATE          NOT NULL
);
CREATE INDEX claim_comment_claim ON claim_comment (sheet_id, claim_id, id);

-- The as-of view shows a claim's comments as they stood at the end of a date.
CREATE TRIGGER journal_claim_comment AFTER INSERT, UPDATE, DELETE ON claim_comment FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
