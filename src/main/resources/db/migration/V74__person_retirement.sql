-- A retired person may be unretired: they are then no longer retired, and the retirement is kept as a
-- past one, from its from-date to the day they were unretired. A claim dated after the from-date and
-- before the to-date of a past retirement is refused, as one after a current retirement is.
CREATE TABLE person_retirement (
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    to_date   DATE   NOT NULL
);
CREATE INDEX person_retirement_person ON person_retirement (person_id);
CREATE TRIGGER person_retirement_history AFTER INSERT, UPDATE, DELETE ON person_retirement FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
