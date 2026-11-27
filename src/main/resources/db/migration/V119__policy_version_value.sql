-- Each policy version records the value its setting was given, as shown (money with two decimals,
-- terms in days, rounding by its mode name).
ALTER TABLE policy_version ADD COLUMN setting_value VARCHAR(100);

-- The versions already made take the value recorded for their setting from their from-date.
UPDATE policy_version p
SET setting_value = (
    SELECT CASE
               WHEN s.setting_value IS NULL THEN ''
               WHEN s.setting_key = 'rounding' THEN
                   CASE CAST(s.setting_value AS INTEGER) WHEN 1 THEN 'half-up' WHEN 2 THEN 'half-even' ELSE '' END
               WHEN s.setting_key = 'terms' THEN CAST(CAST(s.setting_value AS INTEGER) AS VARCHAR(100))
               ELSE CAST(s.setting_value AS VARCHAR(100))
           END
    FROM sheet_setting s
    WHERE s.sheet_id = p.sheet_id AND s.setting_key = p.setting_key AND s.from_date = p.from_date);
