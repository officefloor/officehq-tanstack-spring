-- Settings that carry a figure are dated: the floor, the late percent, the terms (the sheet's, key
-- terms, and each grade's, key terms-<grade>), the clerk limit and the cap. Each value applies from its
-- from-date until the next later from-date of the same key; a sheet has at most one value per key and
-- from-date (saving one again replaces it). Before every from-date of a key the sheet's starting
-- value applies (floor 1.00, late percent 0.00, terms 14; a grade's terms: the sheet's terms; clerk
-- limit and cap: none). The value is kept as written (two decimals, or whole days); empty (NULL) for
-- a clerk limit or cap means none from that date.
CREATE TABLE sheet_setting (
    sheet_id    VARCHAR(100) NOT NULL REFERENCES sheet (id),
    setting_key VARCHAR(30)  NOT NULL,
    from_date   DATE         NOT NULL,
    setting_value VARCHAR(30),
    CONSTRAINT sheet_setting_pk PRIMARY KEY (sheet_id, setting_key, from_date)
);

-- Values set before settings were dated apply from the beginning of time.
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', DATE '0001-01-01', CAST(due_floor AS VARCHAR) FROM sheet WHERE due_floor <> 1.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', DATE '0001-01-01', CAST(late_pct AS VARCHAR) FROM sheet WHERE late_pct <> 0.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', DATE '0001-01-01', CAST(terms_days AS VARCHAR) FROM sheet WHERE terms_days <> 14;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', DATE '0001-01-01', CAST(clerk_limit AS VARCHAR) FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', DATE '0001-01-01', CAST(due_cap AS VARCHAR) FROM sheet WHERE due_cap IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT sheet_id, 'terms-' || grade, DATE '0001-01-01', CAST(terms_days AS VARCHAR) FROM sheet_grade_terms;

ALTER TABLE sheet DROP COLUMN due_floor;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN terms_days;
ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN due_cap;
DROP TABLE sheet_grade_terms;
