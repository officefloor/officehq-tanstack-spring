-- Settings that carry a figure are dated: each value is recorded from a from-date, and the value
-- in force on a date is the one with the latest from-date on or before it (before every from-date:
-- the sheet's starting value, or none). Keys: clerk-limit, floor, terms, terms-A, terms-B,
-- terms-C, late-pct, cap. A null value is a blank one (no limit, no cap, the sheet's terms).
CREATE TABLE sheet_setting (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(40)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(40)
);
CREATE UNIQUE INDEX sheet_setting_key_from ON sheet_setting (sheet_id, setting_key, from_date);

-- The values already set held on every date: they are recorded from the earliest date.
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', DATE '0001-01-01', CAST(clerk_limit AS VARCHAR) FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', DATE '0001-01-01', CAST(floor_due AS VARCHAR) FROM sheet WHERE floor_due <> 1.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', DATE '0001-01-01', CAST(terms_days AS VARCHAR) FROM sheet WHERE terms_days <> 14;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-A', DATE '0001-01-01', CAST(terms_a_days AS VARCHAR) FROM sheet WHERE terms_a_days IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-B', DATE '0001-01-01', CAST(terms_b_days AS VARCHAR) FROM sheet WHERE terms_b_days IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-C', DATE '0001-01-01', CAST(terms_c_days AS VARCHAR) FROM sheet WHERE terms_c_days IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', DATE '0001-01-01', CAST(late_pct AS VARCHAR) FROM sheet WHERE late_pct <> 0.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', DATE '0001-01-01', CAST(cap_due AS VARCHAR) FROM sheet WHERE cap_due IS NOT NULL;

ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN floor_due;
ALTER TABLE sheet DROP COLUMN terms_days;
ALTER TABLE sheet DROP COLUMN terms_a_days;
ALTER TABLE sheet DROP COLUMN terms_b_days;
ALTER TABLE sheet DROP COLUMN terms_c_days;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN cap_due;
