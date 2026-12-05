-- The people a claim is shared with, in the order the shares were added: each holds a share (two
-- decimals, more than 0.00) of the claim's due; the shares of a claim total at most 100.00.
CREATE TABLE claim_share (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    claim_id  BIGINT       NOT NULL REFERENCES claim (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2) NOT NULL CHECK (share > 0)
);
CREATE INDEX claim_share_claim ON claim_share (sheet_id, claim_id, id);

-- The as-of view shows a claim's shares as they stood at the end of a date.
CREATE TRIGGER journal_claim_share AFTER INSERT, UPDATE, DELETE ON claim_share FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
