-- Period numbering: from this date (none: off), a claim opened while the sheet's today is on or
-- after it is numbered within its period: <period name>-<n>, counting from 1 in each period, and a
-- claim in no period X-<n> in its own sequence. Claims opened before keep their sheet-wide numbers;
-- the sheet-wide sequence (sheet.last_claim_number) carries on if the setting is cleared.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;

-- A claim's number (and the number a correction names) is now text: 1, 2, ... or P1-1, X-1, ...
ALTER TABLE claim ALTER COLUMN claim_number SET DATA TYPE VARCHAR(120);
ALTER TABLE claim ALTER COLUMN corrects_number SET DATA TYPE VARCHAR(120);

-- The last number given out in each per-period sequence of a sheet: keyed by the period's id, or
-- 'none' for the sequence of claims in no period.
CREATE TABLE claim_sequence (
    sheet_id    VARCHAR(100) NOT NULL REFERENCES sheet (id),
    seq_key     VARCHAR(40)  NOT NULL,
    last_number BIGINT       NOT NULL,
    PRIMARY KEY (sheet_id, seq_key)
);
