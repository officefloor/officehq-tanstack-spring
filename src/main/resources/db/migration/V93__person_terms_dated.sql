-- Dated person terms: besides the terms a person holds from the beginning of time (person.terms),
-- they may hold terms from a date (terms NULL: none then; their grade's, else the sheet's, apply).
-- The terms in force on a date are those with the latest from-date on or before it, else the
-- person's terms from the beginning of time. Recording terms from a from-date already held replaces them.
CREATE TABLE person_terms (
    person_id BIGINT  NOT NULL REFERENCES person (id),
    from_date DATE    NOT NULL,
    terms     INTEGER
);
CREATE INDEX person_terms_person ON person_terms (person_id);
CREATE TRIGGER person_terms_history AFTER INSERT, UPDATE, DELETE ON person_terms FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
