-- Each policy version keeps the value it set (none: the setting cleared), so the versions can be shown.
-- Versions recorded before carry the value the store holds for their key and from-date now.
ALTER TABLE policy_version ADD COLUMN setting_value VARCHAR(255);

UPDATE policy_version pv SET setting_value = (
    SELECT s.setting_value FROM sheet_setting s
    WHERE s.sheet_id = pv.sheet_id AND s.setting_key = pv.setting_key AND s.from_date = pv.from_date);
