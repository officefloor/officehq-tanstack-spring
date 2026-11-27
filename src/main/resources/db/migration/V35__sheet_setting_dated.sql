-- Settings that carry a figure are dated: each value is recorded from a from-date, and the value in
-- force on a date is the one with the latest from-date on or before it (before every from-date, the
-- sheet's starting value). A value is blank where the setting allows none (no clerk limit, no cap, a
-- grade on the sheet's terms). A save with a from-date already recorded replaces that value.
CREATE TABLE sheet_setting (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(30)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(30),
    CONSTRAINT sheet_setting_unique UNIQUE (sheet_id, setting_key, from_date)
);

-- carry any value already set over as in force from the beginning
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', DATE '0001-01-01', CAST(clerk_limit AS VARCHAR) FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', DATE '0001-01-01', CAST(due_cap AS VARCHAR) FROM sheet WHERE due_cap IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', DATE '0001-01-01', CAST(due_floor AS VARCHAR) FROM sheet WHERE due_floor <> 1.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', DATE '0001-01-01', CAST(late_pct AS VARCHAR) FROM sheet WHERE late_pct <> 0.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', DATE '0001-01-01', CAST(terms_days AS VARCHAR) FROM sheet WHERE terms_days <> 14;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-A', DATE '0001-01-01', CAST(terms_days_a AS VARCHAR) FROM sheet WHERE terms_days_a IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-B', DATE '0001-01-01', CAST(terms_days_b AS VARCHAR) FROM sheet WHERE terms_days_b IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-C', DATE '0001-01-01', CAST(terms_days_c AS VARCHAR) FROM sheet WHERE terms_days_c IS NOT NULL;

ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN due_cap;
ALTER TABLE sheet DROP COLUMN due_floor;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN terms_days;
ALTER TABLE sheet DROP COLUMN terms_days_a;
ALTER TABLE sheet DROP COLUMN terms_days_b;
ALTER TABLE sheet DROP COLUMN terms_days_c;
