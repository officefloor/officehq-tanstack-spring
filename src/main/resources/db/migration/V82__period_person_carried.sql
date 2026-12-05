-- Closing (or soft-closing) a period also fixes each person's carried figure for it at that moment,
-- one row per person on the sheet then; a person added later has no row (0.00). Reopening removes
-- the rows, so the figure is live again.
CREATE TABLE period_person_carried (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    carried   DECIMAL(15, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);

CREATE TRIGGER journal_period_person_carried AFTER INSERT, UPDATE, DELETE ON period_person_carried FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
