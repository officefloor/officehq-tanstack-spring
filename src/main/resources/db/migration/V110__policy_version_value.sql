-- A policy version records the value its change set (NULL: blank). The versions made before this are given the value
-- recorded for their setting from their from-date, where the store still holds it.
ALTER TABLE policy_version ADD COLUMN setting_value VARCHAR(200);

UPDATE policy_version v
   SET setting_value = (SELECT d.setting_value FROM sheet_setting_dated d
                         WHERE d.sheet_id = v.sheet_id AND d.setting_key = v.setting_key
                           AND d.from_date = COALESCE(v.from_date, DATE '0001-01-01'));
