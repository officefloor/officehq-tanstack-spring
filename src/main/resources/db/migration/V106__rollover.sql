-- Each year-end rollover made on a sheet, so the last one can be undone on the same sheet-today by
-- the steward who made it: the periods it generated (comma-separated ids) and the opening balances
-- it set (period:person:amount, semicolon-separated).
CREATE TABLE rollover (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100)  NOT NULL,
    made_by     VARCHAR(100)  NOT NULL,
    made_on     DATE          NOT NULL,
    fy          INT           NOT NULL,
    period_ids  VARCHAR(4000) NOT NULL,
    openings    CLOB          NOT NULL,
    undone      BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX rollover_sheet ON rollover (sheet_id, id);
