-- Each year rollover made on a sheet, so the last one can be undone on the sheet-today it was made
-- by the steward who made it. The periods it generated and the opening balances it set point at it.
CREATE TABLE rollover (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    made_by  VARCHAR(200) NOT NULL,
    made_on  DATE         NOT NULL,
    fy       INT          NOT NULL,
    undone   BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX rollover_sheet ON rollover (sheet_id);
ALTER TABLE period ADD COLUMN rollover_id BIGINT REFERENCES rollover (id);
ALTER TABLE opening_balance ADD COLUMN rollover_id BIGINT REFERENCES rollover (id);
