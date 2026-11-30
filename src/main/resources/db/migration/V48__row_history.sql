-- The history of the rows a person's figures are worked from: every insert, update and delete of a
-- row of these tables writes the row as it then stands (present = FALSE once it is gone), stamped
-- with the sheet's today at that moment. A statement taken as of a date rebuilds these rows as they
-- stood at the end of that date from the entries stamped on or before it.
CREATE TABLE row_history (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(255)  NOT NULL,
    table_name VARCHAR(64)   NOT NULL,
    row_key    VARCHAR(4000) NOT NULL,
    change_day DATE          NOT NULL,
    present    BOOLEAN       NOT NULL,
    row_data   VARBINARY(1000000)
);
CREATE INDEX row_history_sheet ON row_history (sheet_id, change_day, id);

CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER person_grade_history AFTER INSERT, UPDATE, DELETE ON person_grade FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER person_hold_history AFTER INSERT, UPDATE, DELETE ON person_hold FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER rate_history AFTER INSERT, UPDATE, DELETE ON rate FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER dated_setting_history AFTER INSERT, UPDATE, DELETE ON dated_setting FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
