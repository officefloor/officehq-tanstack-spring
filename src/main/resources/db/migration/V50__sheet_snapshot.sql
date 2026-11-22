-- The sheet as it stood after each change: every row kept for the sheet, taken once the change is
-- stored, with the sheet's today at that moment. An as-of view shows the last one taken on or
-- before its date.
CREATE TABLE sheet_snapshot (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)          NOT NULL,
    taken_on DATE                  NOT NULL,
    rows_data BINARY LARGE OBJECT  NOT NULL
);
CREATE INDEX sheet_snapshot_sheet ON sheet_snapshot (sheet_id, taken_on, id);
