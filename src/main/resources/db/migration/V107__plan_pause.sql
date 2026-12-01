-- A plan's pauses: paused on the sheet's today, resumed (null while still paused) on a later today. A
-- plan date on or after the day it was paused and before the day it was resumed is skipped.
CREATE TABLE plan_pause (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200) NOT NULL REFERENCES sheet (id),
    plan_id     BIGINT       NOT NULL REFERENCES plan (id),
    paused_on   DATE         NOT NULL,
    resumed_on  DATE
);
CREATE INDEX plan_pause_sheet ON plan_pause (sheet_id);
CREATE TRIGGER plan_pause_history AFTER INSERT, UPDATE, DELETE ON plan_pause FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
