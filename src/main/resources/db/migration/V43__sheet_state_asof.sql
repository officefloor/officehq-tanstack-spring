-- The whole sheet as it stood at the end of a day, for showing the screen as of a date: written as the sheet's today
-- moves off that day (end_of), so it holds every change made while the today was on or before it. state is every
-- row the sheet owns (the sheet row, and every table keyed by the sheet, directly or through a parent), serialised.
CREATE TABLE asof_sheet_state (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    end_of   DATE         NOT NULL,
    state    BLOB         NOT NULL
);
CREATE INDEX asof_sheet_state_sheet ON asof_sheet_state (sheet_id, end_of, id);
