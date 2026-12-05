-- A person's own terms can be dated: each row records the terms (NULL: none of their own) that apply
-- from its from-date until the person's next dated terms. Before the earliest from-date the
-- person's undated terms (person.terms) apply, as before.
CREATE TABLE person_terms (
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    terms     INT
);
CREATE INDEX person_terms_person ON person_terms (person_id);

CREATE TRIGGER journal_person_terms AFTER INSERT, UPDATE, DELETE ON person_terms FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
