-- A statement may be taken as of a date on or before the sheet's today: it binds the person's claims
-- as they stood at the end of that date, replaying only the changes made while the sheet's today was
-- on or before it. Each change it replays records the sheet's today when it was made (set_on).

-- The date a statement was taken as of; null for one taken now (its date is taken_on).
ALTER TABLE statement ADD COLUMN as_of DATE;

-- The sheet's today when the person was added; null for people added before it was kept.
ALTER TABLE person ADD COLUMN added_on DATE;
-- The sheet's today when the person was retired; null: counts from the beginning of time.
ALTER TABLE person ADD COLUMN retired_on DATE;
-- The sheet's today when a hold was put on; null: counts from the beginning of time.
ALTER TABLE person_hold ADD COLUMN set_on DATE;

-- Every rate set, in the order set, with the sheet's today then.
CREATE TABLE rate_change (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade     VARCHAR(10)  NOT NULL,
    from_date DATE,
    to_date   DATE,
    pct       DECIMAL(7, 2) NOT NULL,
    set_on    DATE         NOT NULL
);
CREATE INDEX rate_change_sheet ON rate_change (sheet_id, id);
INSERT INTO rate_change (sheet_id, grade, from_date, to_date, pct, set_on)
    SELECT sheet_id, grade, from_date, to_date, pct, DATE '0001-01-01' FROM rate ORDER BY id;

-- Every dated setting value recorded, in the order recorded, with the sheet's today then.
CREATE TABLE dated_setting_change (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(30)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(30),
    set_on        DATE         NOT NULL
);
CREATE INDEX dated_setting_change_sheet ON dated_setting_change (sheet_id, id);
INSERT INTO dated_setting_change (sheet_id, setting_key, from_date, setting_value, set_on)
    SELECT sheet_id, setting_key, from_date, setting_value, DATE '0001-01-01' FROM dated_setting ORDER BY id;

-- Each time a person's claims were bound (a statement taken) or freed (a statement cancelled), with
-- the sheet's today then, and the claims bound with their figures.
CREATE TABLE statement_binding (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    on_date   DATE         NOT NULL
);
CREATE INDEX statement_binding_person ON statement_binding (sheet_id, person_id, id);
CREATE TABLE statement_binding_claim (
    binding_id BIGINT NOT NULL REFERENCES statement_binding (id),
    claim_id   BIGINT NOT NULL,
    stated_due DECIMAL(14, 2)
);
