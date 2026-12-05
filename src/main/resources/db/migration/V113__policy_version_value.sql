-- The value a policy version set its setting to, shown in the policy viewer. Versions already made
-- take the value recorded for their key and from-date (NULL when it is no longer recorded).
ALTER TABLE sheet_policy_version ADD COLUMN setting_value VARCHAR(100);

UPDATE sheet_policy_version v SET setting_value = (
    SELECT s.setting_value FROM sheet_setting s
    WHERE s.sheet_id = v.sheet_id AND s.setting_key = v.setting_key
      AND (s.from_date = v.from_date OR (s.from_date IS NULL AND v.from_date IS NULL)));

-- The journal trigger reads the table's columns when it is created: create it again so it knows
-- the new column.
DROP TRIGGER journal_sheet_policy_version;
CREATE TRIGGER journal_sheet_policy_version AFTER INSERT, UPDATE, DELETE ON sheet_policy_version FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
