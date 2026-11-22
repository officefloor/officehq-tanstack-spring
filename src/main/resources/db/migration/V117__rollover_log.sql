-- Each year end rollover made on a sheet: who made it, on which sheet-today, the old fiscal year,
-- and the periods and opening balances it made (ids, comma separated), so the last one can be
-- undone the same day by the steward who made it. Undone is set once it is undone.
CREATE TABLE rollover_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100)  NOT NULL,
    made_by     VARCHAR(100)  NOT NULL,
    made_on     DATE          NOT NULL,
    fy          VARCHAR(20)   NOT NULL,
    period_ids  VARCHAR(4000) NOT NULL,
    opening_ids VARCHAR(4000) NOT NULL,
    undone      BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX rollover_log_sheet ON rollover_log (sheet_id);
