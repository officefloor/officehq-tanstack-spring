-- Each person's opening balance for a period (one row per person given one): the amounts pasted as
-- opening balances, added up. It is part of the person's carried figure for the period.
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    amount    DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
CREATE TRIGGER period_person_opening_history AFTER INSERT, UPDATE, DELETE ON period_person_opening FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
