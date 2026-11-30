-- Each person's carried figure for a period, fixed when the period was closed or soft-closed (one row
-- per person on the sheet at that moment), as its per-person totals are; removed again when the period
-- is reopened. A person added after the close has no row and shows 0.00 carried for it.
CREATE TABLE period_person_carried (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    carried   DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
CREATE TRIGGER period_person_carried_history AFTER INSERT, UPDATE, DELETE ON period_person_carried FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
