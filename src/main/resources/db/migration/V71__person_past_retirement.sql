-- A retired person can be unretired: their retirement is kept as a past retirement, from its
-- from-date to the day they were unretired, one row per retirement in the order they ended. A claim
-- dated after the from and before the to of one is refused, as one after a retirement is.
CREATE TABLE person_past_retirement (
    person_id BIGINT  NOT NULL REFERENCES person (id),
    position  INTEGER NOT NULL,
    from_date DATE    NOT NULL,
    to_date   DATE    NOT NULL,
    PRIMARY KEY (person_id, position)
);
CREATE TRIGGER journal_person_past_retirement AFTER INSERT, UPDATE, DELETE ON person_past_retirement FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
