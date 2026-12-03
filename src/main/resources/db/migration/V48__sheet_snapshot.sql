-- A sheet can be shown as of a past date: as it stood at the end of that day, counting only the
-- changes made while the sheet's today was on or before it. After every change taken on a sheet,
-- the sheet's whole state (every row kept for it) is recorded with the sheet's today then.
CREATE TABLE sheet_snapshot (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    today    DATE         NOT NULL,
    state    BLOB         NOT NULL
);
CREATE INDEX sheet_snapshot_sheet ON sheet_snapshot (sheet_id, id);
