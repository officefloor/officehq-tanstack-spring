-- A claim's external reference (null when none), and its key (lower-cased) by which a reference is
-- unique on its sheet, compared without regard to case.
ALTER TABLE claim ADD COLUMN ref VARCHAR(200);
ALTER TABLE claim ADD COLUMN ref_key VARCHAR(200);
CREATE UNIQUE INDEX claim_ref_key ON claim (sheet_id, ref_key);
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
