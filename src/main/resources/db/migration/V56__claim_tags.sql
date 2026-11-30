-- A claim's tags: trimmed, lower-cased, repeats dropped, sorted and comma separated (null when none).
ALTER TABLE claim ADD COLUMN tags VARCHAR(1000);
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
-- Every tag ever used on a sheet, once each: the sheet keeps a due-total for each, even once no claim
-- carries it any more.
CREATE TABLE sheet_tag (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    tag      VARCHAR(1000) NOT NULL,
    CONSTRAINT sheet_tag_once UNIQUE (sheet_id, tag)
);
CREATE TRIGGER sheet_tag_history AFTER INSERT, UPDATE, DELETE ON sheet_tag FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
