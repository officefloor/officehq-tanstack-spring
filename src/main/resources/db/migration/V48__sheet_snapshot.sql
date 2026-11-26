-- The sheet's figures as they stood at the end of a day: written each time the sheet's today moves off
-- last_day, so a statement can be taken as of a past date (every change made while the sheet's today was
-- on or before it counts, every later one does not).
CREATE TABLE sheet_snapshot (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    last_day  DATE         NOT NULL,
    state     CLOB         NOT NULL
);
CREATE INDEX sheet_snapshot_sheet ON sheet_snapshot (sheet_id, last_day, id);
