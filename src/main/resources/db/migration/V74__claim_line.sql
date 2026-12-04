-- The lines of a claim, oldest first: a label, a whole quantity (at least 1) and a unit amount (two
-- decimals). A claim with lines has the amount of its lines: the quantities times the unit amounts added up.
CREATE TABLE claim_line (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    claim_id BIGINT         NOT NULL REFERENCES claim (id),
    label    VARCHAR(200)   NOT NULL,
    qty      INT            NOT NULL CHECK (qty >= 1),
    unit     DECIMAL(15, 2) NOT NULL
);
CREATE INDEX claim_line_claim ON claim_line (sheet_id, claim_id, id);

-- The as-of view shows a claim's lines as they stood at the end of a date.
CREATE TRIGGER journal_claim_line AFTER INSERT, UPDATE, DELETE ON claim_line FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
