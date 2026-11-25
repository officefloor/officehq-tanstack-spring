-- The sheet's state as it stood at the end of each of its todays: taken each time the sheet's today
-- changes, stamped with the today it was the end of (a statement as of a date reads the state then).
CREATE TABLE sheet_history (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    today     DATE         NOT NULL,
    state     CLOB         NOT NULL
);
CREATE INDEX sheet_history_sheet ON sheet_history (sheet_id, today, id);
