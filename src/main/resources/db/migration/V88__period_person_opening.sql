-- Each person's opening balance for a period: an amount added to their carried figure for it.
-- Pasted openings add to the amount already held; a person with no row has 0.00.
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    amount    DECIMAL(15, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);

CREATE TRIGGER journal_period_person_opening AFTER INSERT, UPDATE, DELETE ON period_person_opening FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
