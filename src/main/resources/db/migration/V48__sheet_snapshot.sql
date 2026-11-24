-- The as-of view: after every change to a sheet, the whole of the sheet's stored data as it then
-- stands, stamped with the sheet's today when the change was made (recorded_on). The sheet as it
-- stood at the end of a date is the last snapshot recorded on or before it. The sheet as first
-- loaded (before any change) is kept with no date (recorded_on empty): it stands for every date
-- before the first change. Kept apart from the sheet's own tables (no reference to the sheet), so
-- rebuilding the sheet as of a date never touches it.
CREATE TABLE sheet_snapshot (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_ref   VARCHAR(100) NOT NULL,
    recorded_on DATE,
    data        BLOB         NOT NULL
);
CREATE INDEX sheet_snapshot_sheet ON sheet_snapshot (sheet_ref, id);
