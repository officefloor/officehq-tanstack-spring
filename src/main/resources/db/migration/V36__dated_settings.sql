-- Settings that carry a figure are dated: each saved value holds from its from-date, until a later
-- from-date of the same key. Keys: floor, late-pct, terms, terms-A, terms-B, terms-C, clerk-limit,
-- cap. A value is null where the key allows blank (no clerk limit, no cap, a grade using the
-- sheet's terms). Before every from-date the key has its starting value (floor 1.00, late-pct 0.00,
-- terms 14, otherwise blank). A save with a from-date already recorded replaces that value.
CREATE TABLE sheet_setting (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(40)    NOT NULL,
    from_date     DATE           NOT NULL,
    setting_value DECIMAL(14, 2),
    CONSTRAINT sheet_setting_key_from UNIQUE (sheet_id, setting_key, from_date)
);

-- What the sheets hold now applies from the earliest date.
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
