-- A statement may be taken as of a date on or before the sheet's today: as_of is that date (NULL: taken now).
ALTER TABLE statement ADD COLUMN as_of DATE;

-- The sheet as it stood at the end of a day: written as the sheet's today moves off that day (end_of), so it holds
-- every change made while the today was on or before it. A statement as of a date reads the latest one at or before
-- that date. Each part below copies the rows that decide a claim's figure.
CREATE TABLE asof_mark (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200) NOT NULL REFERENCES sheet (id),
    end_of      DATE         NOT NULL,
    policy_date VARCHAR(200)
);
CREATE INDEX asof_mark_sheet ON asof_mark (sheet_id, end_of, id);

CREATE TABLE asof_claim (
    mark_id        BIGINT         NOT NULL REFERENCES asof_mark (id),
    claim_id       BIGINT         NOT NULL,
    person_id      BIGINT         NOT NULL,
    amount         DECIMAL(12, 2) NOT NULL,
    claim_date     DATE           NOT NULL,
    status         VARCHAR(10)    NOT NULL,
    settled_due    NUMERIC(14, 2),
    stated         BOOLEAN        NOT NULL,
    stated_due     NUMERIC(14, 2),
    corrects       VARCHAR(200),
    number_label   VARCHAR(200),
    due_by         DATE           NOT NULL,
    deferred_until DATE
);
CREATE INDEX asof_claim_mark ON asof_claim (mark_id, person_id);

CREATE TABLE asof_person (
    mark_id      BIGINT       NOT NULL REFERENCES asof_mark (id),
    person_id    BIGINT       NOT NULL,
    name         VARCHAR(200) NOT NULL,
    retired_from DATE,
    terms        INT
);
CREATE INDEX asof_person_mark ON asof_person (mark_id, person_id);

CREATE TABLE asof_person_grade (
    mark_id   BIGINT     NOT NULL REFERENCES asof_mark (id),
    person_id BIGINT     NOT NULL,
    from_date DATE,
    grade     VARCHAR(1) NOT NULL
);
CREATE INDEX asof_person_grade_mark ON asof_person_grade (mark_id, person_id);

CREATE TABLE asof_person_hold (
    mark_id   BIGINT NOT NULL REFERENCES asof_mark (id),
    person_id BIGINT NOT NULL,
    from_date DATE,
    to_date   DATE
);
CREATE INDEX asof_person_hold_mark ON asof_person_hold (mark_id, person_id);

CREATE TABLE asof_rate (
    mark_id   BIGINT        NOT NULL REFERENCES asof_mark (id),
    grade     VARCHAR(1)    NOT NULL,
    from_date DATE,
    to_date   DATE,
    rate      DECIMAL(7, 2) NOT NULL
);
CREATE INDEX asof_rate_mark ON asof_rate (mark_id);

CREATE TABLE asof_setting (
    mark_id       BIGINT       NOT NULL REFERENCES asof_mark (id),
    setting_key   VARCHAR(50)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(200)
);
CREATE INDEX asof_setting_mark ON asof_setting (mark_id);
