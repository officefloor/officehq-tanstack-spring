-- Settings that carry a figure are dated: each saved value is in force from its from-date until the
-- key's next one. A value of none (a cleared clerk limit, cap or grade's terms) is kept as null.
-- Before every from-date a key takes its starting value (floor 1.00, late percent 0.00, terms 14;
-- the others none). Values already saved are carried over as in force from the beginning of time.
CREATE TABLE setting_value (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255) NOT NULL REFERENCES sheet (id),
    setting_key VARCHAR(40) NOT NULL,
    from_date DATE NOT NULL,
    setting_value VARCHAR(40),
    CONSTRAINT setting_value_unique UNIQUE (sheet_id, setting_key, from_date)
);
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'floor', DATE '0001-01-01', CAST(floor AS VARCHAR) FROM sheet WHERE floor <> 1.00;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'late-pct', DATE '0001-01-01', CAST(late_pct AS VARCHAR) FROM sheet WHERE late_pct <> 0.00;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms', DATE '0001-01-01', CAST(terms AS VARCHAR) FROM sheet WHERE terms <> 14;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-A', DATE '0001-01-01', CAST(terms_a AS VARCHAR) FROM sheet WHERE terms_a IS NOT NULL;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-B', DATE '0001-01-01', CAST(terms_b AS VARCHAR) FROM sheet WHERE terms_b IS NOT NULL;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'terms-C', DATE '0001-01-01', CAST(terms_c AS VARCHAR) FROM sheet WHERE terms_c IS NOT NULL;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'clerk-limit', DATE '0001-01-01', CAST(clerk_limit AS VARCHAR) FROM sheet WHERE clerk_limit IS NOT NULL;
INSERT INTO setting_value (sheet_id, setting_key, from_date, setting_value)
    SELECT id, 'cap', DATE '0001-01-01', CAST(cap AS VARCHAR) FROM sheet WHERE cap IS NOT NULL;
ALTER TABLE sheet DROP COLUMN floor;
ALTER TABLE sheet DROP COLUMN late_pct;
ALTER TABLE sheet DROP COLUMN terms;
ALTER TABLE sheet DROP COLUMN terms_a;
ALTER TABLE sheet DROP COLUMN terms_b;
ALTER TABLE sheet DROP COLUMN terms_c;
ALTER TABLE sheet DROP COLUMN clerk_limit;
ALTER TABLE sheet DROP COLUMN cap;
