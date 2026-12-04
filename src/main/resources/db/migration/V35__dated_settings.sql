-- Settings that carry a figure are dated: each value is recorded from a from-date (NULL: from the
-- beginning of time), and the value in force on a date is the one with the latest from-date on or
-- before it. Keys: floor, late-pct, terms, terms-A, terms-B, terms-C, clerk-limit, cap. A NULL value
-- is "none" (a clerk limit or a cap). Before every from-date a key takes the sheet's starting value
-- (floor 1.00, late-pct 0.00, terms 14; none for the others). The values a sheet held before
-- settings were dated are carried over as in force from the beginning of time.
CREATE TABLE sheet_setting (
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(20)  NOT NULL,
    from_date     DATE,
    setting_value VARCHAR(40)
);
CREATE INDEX sheet_setting_sheet ON sheet_setting (sheet_id);

INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', NULL, CAST(floor AS VARCHAR) FROM sheet WHERE floor <> 1.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', NULL, CAST(late_pct AS VARCHAR) FROM sheet WHERE late_pct <> 0.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', NULL, CAST(terms AS VARCHAR) FROM sheet WHERE terms <> 14;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', NULL, CAST(clerk_limit AS VARCHAR) FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', NULL, CAST(cap AS VARCHAR) FROM sheet WHERE cap IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT sheet_id, 'terms-' || grade, NULL, CAST(terms AS VARCHAR) FROM sheet_grade_terms;

DROP TABLE sheet_grade_terms;
ALTER TABLE sheet DROP COLUMN floor;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN terms;
ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN cap;
