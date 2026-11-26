-- A policy version keeps the value its change set (none: the setting was cleared). Versions made
-- before values were kept take the value recorded for their key and from-date.
ALTER TABLE policy_version ADD COLUMN setting_value VARCHAR(40);
UPDATE policy_version pv SET setting_value = (
    SELECT sv.setting_value FROM setting_value sv
    WHERE sv.sheet_id = pv.sheet_id AND sv.setting_key = pv.setting_key AND sv.from_date = pv.from_date);
