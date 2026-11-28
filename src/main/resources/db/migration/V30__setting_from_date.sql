-- The settings that carry a figure (the floor, the late percent, the terms and each grade's terms, the clerk limit, the
-- cap) are dated: each value is recorded from a from-date, and the one in force on a date is the latest from-date on or
-- before it. NULL value: the setting is blank from that date (e.g. no clerk limit). The undated settings (the policy
-- date, period numbering from) stay in sheet_setting.
CREATE TABLE sheet_setting_dated (
    sheet_id      VARCHAR(200) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(50)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(200),
    PRIMARY KEY (sheet_id, setting_key, from_date)
);

-- A value saved before settings were dated was in force from the beginning.
INSERT INTO sheet_setting_dated (sheet_id, setting_key, from_date, setting_value)
    SELECT sheet_id, setting_key, DATE '0001-01-01', setting_value FROM sheet_setting
    WHERE setting_key NOT IN ('policy-date', 'period-numbering-from');
DELETE FROM sheet_setting WHERE setting_key NOT IN ('policy-date', 'period-numbering-from');
