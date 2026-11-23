-- The sheet's change history: after each change to a claim, person, rate, setting or the sheet itself,
-- a snapshot of the row as it then stood (null payload: removed), stamped with the sheet's today when
-- the change was made. A figure "as of" a date is rebuilt from the last snapshot made on or before it.
CREATE TABLE history (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)  NOT NULL,
    entity    VARCHAR(40)   NOT NULL,
    entity_id VARCHAR(200)  NOT NULL,
    made_on   DATE          NOT NULL,
    payload   CLOB
);
CREATE INDEX history_sheet ON history (sheet_id, entity, made_on, id);
