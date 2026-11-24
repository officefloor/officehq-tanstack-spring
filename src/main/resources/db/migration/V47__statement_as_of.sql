-- A statement may be taken as of a date on or before the sheet's today. To rebuild how a person's
-- figures stood at the end of a date, each change records the sheet's today when it was made
-- (recorded_on): every change recorded on or before the date counts, every later one does not.
-- A row recorded before this (recorded_on empty) counts on every date.

-- The sheet's today when the person was added: a statement is never taken as of an earlier date.
ALTER TABLE person ADD COLUMN added_on DATE;
-- The sheet's today when the person's retirement date was last set.
ALTER TABLE person ADD COLUMN retired_recorded_on DATE;
ALTER TABLE person_hold ADD COLUMN recorded_on DATE;
ALTER TABLE person_grade ADD COLUMN recorded_on DATE;
-- The sheet's today when the claim was last deferred.
ALTER TABLE claim ADD COLUMN deferred_on DATE;

-- Every rate set, in the order set: a rate's value for its grade and from-date at the end of a date
-- is the last one set on or before it.
CREATE TABLE rate_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    grade       VARCHAR(1)    NOT NULL,
    pct         DECIMAL(5, 2) NOT NULL,
    from_date   DATE,
    to_date     DATE,
    recorded_on DATE          NOT NULL
);
CREATE INDEX rate_log_sheet ON rate_log (sheet_id, id);

-- Every dated setting value recorded (or every value of a key dropped: forgotten), in the order made.
CREATE TABLE sheet_setting_log (
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    seq           INT          NOT NULL,
    setting_key   VARCHAR(30)  NOT NULL,
    from_date     DATE,
    setting_value VARCHAR(30),
    forgotten     BOOLEAN      NOT NULL,
    recorded_on   DATE         NOT NULL,
    CONSTRAINT sheet_setting_log_pk PRIMARY KEY (sheet_id, seq)
);

-- Every binding of a person's claims, in the order made: a statement binds the claims it counted
-- (each to its figure, empty: n/a) and unbinds the rest; cancelling one unbinds them all (a binding
-- with no claims). The claims bound at the end of a date are those of the last binding made on or
-- before it.
CREATE TABLE statement_binding (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id   BIGINT       NOT NULL REFERENCES person (id),
    recorded_on DATE         NOT NULL
);
CREATE INDEX statement_binding_person ON statement_binding (sheet_id, person_id, id);
CREATE TABLE statement_binding_claim (
    binding_id BIGINT NOT NULL REFERENCES statement_binding (id),
    claim_id   BIGINT NOT NULL,
    stated_due DECIMAL(14, 2)
);
