-- The last rollover made on each sheet, kept so the steward who made it can undo it on the same
-- sheet-today: the periods it generated (ids, space-separated), the period its openings went to and
-- the amounts it added there (person_id=amount, space-separated). Removed once undone.
CREATE TABLE rollover_record (
    sheet_id         VARCHAR(100) NOT NULL PRIMARY KEY,
    made_by          VARCHAR(100) NOT NULL,
    made_on          DATE         NOT NULL,
    fy               INT          NOT NULL,
    period_ids       TEXT         NOT NULL,
    first_period_id  BIGINT,
    openings         TEXT         NOT NULL
);
