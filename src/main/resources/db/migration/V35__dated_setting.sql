-- Settings that carry a figure are dated: each value recorded for a key holds from its from-date
-- until the next one. The value in force on a date is the one with the latest from-date on or
-- before it; before every from-date the sheet's starting value (floor 1.00, late percent 0.00,
-- terms 14; none for the clerk limit, the cap and a grade's terms). A null value is a recorded
-- blank (no clerk limit, no cap).
-- Keys: clerk-limit, floor, terms, terms-<grade>, late-pct, cap.
CREATE TABLE dated_setting (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(30)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(30),
    CONSTRAINT dated_setting_unique UNIQUE (sheet_id, setting_key, from_date)
);

-- Values set before settings were dated keep holding from the beginning of time.
INSERT INTO dated_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', DATE '0001-01-01', CAST(clerk_limit AS VARCHAR(30)) FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO dated_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', DATE '0001-01-01', CAST(floor AS VARCHAR(30)) FROM sheet WHERE floor <> 1.00;
INSERT INTO dated_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', DATE '0001-01-01', CAST(terms AS VARCHAR(30)) FROM sheet WHERE terms <> 14;
INSERT INTO dated_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', DATE '0001-01-01', CAST(late_pct AS VARCHAR(30)) FROM sheet WHERE late_pct <> 0.00;
INSERT INTO dated_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', DATE '0001-01-01', CAST(cap AS VARCHAR(30)) FROM sheet WHERE cap IS NOT NULL;
INSERT INTO dated_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT sheet_id, 'terms-' || grade, DATE '0001-01-01', CAST(terms AS VARCHAR(30)) FROM grade_terms;

DROP TABLE grade_terms;
ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN floor;
ALTER TABLE sheet DROP COLUMN terms;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN cap;
