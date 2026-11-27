-- A statement taken as of a date (on or before the sheet's today): that date stands in for the
-- sheet's today in its figures, and the row shows it as the statement date. None: taken now.
ALTER TABLE statement ADD COLUMN as_of DATE;

-- The sheet as it stood each time its today changed: every change made while the sheet's today was
-- today_before is in the state, none made from today_after on. A statement as of a date reads the
-- last state whose today_before is on or before that date and whose today_after is after it.
CREATE TABLE sheet_history (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(100) NOT NULL REFERENCES sheet (id),
    today_before DATE         NOT NULL,
    today_after  DATE         NOT NULL,
    state        CLOB         NOT NULL
);
CREATE INDEX sheet_history_sheet ON sheet_history (sheet_id, id);
