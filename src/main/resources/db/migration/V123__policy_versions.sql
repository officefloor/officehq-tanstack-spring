-- The policy settings (rounding, floor, cap, terms, late-pct, clerk-limit) are versioned together:
-- every change to one of them is a new version of the sheet's policy, numbered from 1 in the order
-- made. A version keeps the setting it changed, its value (null: blank) and its from-date (null: none,
-- counting on every date). The version in force on a date is the number of versions whose from-date
-- is on or before it (or that have none).
CREATE TABLE policy_version (
    sheet_id      VARCHAR(255) NOT NULL,
    version_no    INT          NOT NULL,
    setting_key   VARCHAR(40)  NOT NULL,
    from_date     DATE,
    setting_value VARCHAR(40),
    PRIMARY KEY (sheet_id, version_no)
);
-- Policy values already saved are its first versions, in from-date order; those kept from the
-- beginning (see V35) have no from-date.
INSERT INTO policy_version (sheet_id, version_no, setting_key, from_date, setting_value)
    SELECT sheet_id, ROW_NUMBER() OVER (PARTITION BY sheet_id ORDER BY from_date, setting_key),
           setting_key, CASE WHEN from_date = DATE '0001-01-01' THEN NULL ELSE from_date END, setting_value
    FROM dated_setting
    WHERE setting_key IN ('rounding', 'floor', 'cap', 'terms', 'late-pct', 'clerk-limit');
CREATE TRIGGER policy_version_history AFTER INSERT, UPDATE, DELETE ON policy_version FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
