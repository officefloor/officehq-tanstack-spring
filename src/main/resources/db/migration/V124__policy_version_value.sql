-- Each policy version records the value its change set, as shown (blank: none). Versions made
-- before this were made from the recorded settings: they take the value recorded for their key
-- from their from-date.
ALTER TABLE policy_version ADD COLUMN setting_value VARCHAR(200);

UPDATE policy_version pv
SET setting_value = (SELECT CASE
                                WHEN pv.setting_key = 'terms' THEN CAST(CAST(s.setting_value AS INT) AS VARCHAR)
                                ELSE CAST(s.setting_value AS VARCHAR)
                            END
                     FROM sheet_setting s
                     WHERE s.sheet_id = pv.sheet_id AND s.setting_key = pv.setting_key
                       AND s.from_date = pv.from_date
                     FETCH FIRST 1 ROWS ONLY)
WHERE pv.setting_key <> 'rounding';
