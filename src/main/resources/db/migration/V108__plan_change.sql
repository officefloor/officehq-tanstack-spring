-- A plan's amount changes: on the sheet's today, the new amount. The plan's amount is the latest; claims
-- generated from then on take it, claims already generated keep theirs.
CREATE TABLE plan_change (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    plan_id     BIGINT         NOT NULL REFERENCES plan (id),
    changed_on  DATE           NOT NULL,
    amount      DECIMAL(17, 2) NOT NULL
);
CREATE INDEX plan_change_sheet ON plan_change (sheet_id);
CREATE TRIGGER plan_change_history AFTER INSERT, UPDATE, DELETE ON plan_change FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
