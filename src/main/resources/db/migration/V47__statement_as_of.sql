-- A statement can be taken as of a past date: the figures as they stood at the end of that date,
-- counting only the changes made while the sheet's today was on or before it. So each change that
-- feeds a figure records the sheet's today when it was made (made_on; null: made before this was
-- kept, taken as counting on every date).

-- Every rate set (a set replaces the rate with the same grade and from-date): the history of rates.
CREATE TABLE rate_change (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade     VARCHAR(1)   NOT NULL,
    from_date DATE,
    to_date   DATE,
    rate      DECIMAL(7, 2) NOT NULL,
    made_on   DATE
);
CREATE INDEX rate_change_sheet ON rate_change (sheet_id, grade);
INSERT INTO rate_change (sheet_id, grade, from_date, to_date, rate, made_on)
    SELECT sheet_id, grade, from_date, to_date, rate, NULL FROM rate;

-- Every dated setting recorded (a record replaces the one with the same key and from-date).
CREATE TABLE setting_change (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(40)  NOT NULL,
    from_date     DATE         NOT NULL,
    setting_value VARCHAR(40),
    made_on       DATE
);
CREATE INDEX setting_change_sheet ON setting_change (sheet_id, setting_key);
INSERT INTO setting_change (sheet_id, setting_key, from_date, setting_value, made_on)
    SELECT sheet_id, setting_key, from_date, setting_value, NULL FROM sheet_setting;

ALTER TABLE person ADD COLUMN added_on DATE;
ALTER TABLE person ADD COLUMN retired_on DATE;
ALTER TABLE person_grade ADD COLUMN made_on DATE;
ALTER TABLE person_hold ADD COLUMN made_on DATE;
-- The sheet's today when the claim's current binding by a statement was made.
ALTER TABLE claim ADD COLUMN stated_on DATE;
