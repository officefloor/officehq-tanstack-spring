-- Dated settings: each setting that carries a figure (the floor, the late percent, the sheet's and
-- each grade's terms, the clerk limit, the cap) is recorded as values from a from-date. The value in
-- force on a date is the one with the latest from-date on or before it; before every from-date the
-- setting has its starting value (floor 1.00, late percent 0.00, terms 14; none for the others). A
-- null value records "none" (no clerk limit, no cap, a grade on the sheet's terms).
CREATE TABLE sheet_setting (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(40)    NOT NULL,
    from_date     DATE           NOT NULL,
    setting_value DECIMAL(14, 2),
    CONSTRAINT sheet_setting_unique UNIQUE (sheet_id, setting_key, from_date)
);

-- The values sheets hold now apply from the beginning of time, so every figure stays as it shows.
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', DATE '0001-01-01', due_floor FROM sheet WHERE due_floor <> 1.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', DATE '0001-01-01', late_pct FROM sheet WHERE late_pct <> 0.00;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', DATE '0001-01-01', terms FROM sheet WHERE terms <> 14;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-A', DATE '0001-01-01', terms_a FROM sheet WHERE terms_a IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-B', DATE '0001-01-01', terms_b FROM sheet WHERE terms_b IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-C', DATE '0001-01-01', terms_c FROM sheet WHERE terms_c IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', DATE '0001-01-01', clerk_limit FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO sheet_setting (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', DATE '0001-01-01', due_cap FROM sheet WHERE due_cap IS NOT NULL;

ALTER TABLE sheet DROP COLUMN due_floor;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN terms;
ALTER TABLE sheet DROP COLUMN terms_a;
ALTER TABLE sheet DROP COLUMN terms_b;
ALTER TABLE sheet DROP COLUMN terms_c;
ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN due_cap;
