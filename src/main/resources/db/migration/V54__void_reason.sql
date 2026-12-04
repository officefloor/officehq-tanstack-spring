-- The sheet's void reasons: trimmed, one row per distinct text. While a sheet has any, voiding a
-- claim needs one of them, kept on the claim.
CREATE TABLE void_reason (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    reason    VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with (null: none given).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);

-- The claim's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
