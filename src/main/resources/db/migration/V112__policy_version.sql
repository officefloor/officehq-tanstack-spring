-- The policy settings (rounding, floor, cap, terms, late-pct, clerk-limit) are versioned together:
-- every change to one of them is a new policy version, numbered from 1 in the order made, with the
-- key changed and the from-date it was recorded from (NULL: counts always). Journalled like the
-- settings, so a sheet seen as of a date shows the versions made by then.
CREATE TABLE sheet_policy_version (
    sheet_id    VARCHAR(100) NOT NULL REFERENCES sheet (id),
    number      INT          NOT NULL,
    setting_key VARCHAR(20)  NOT NULL,
    from_date   DATE,
    CONSTRAINT sheet_policy_version_pk PRIMARY KEY (sheet_id, number)
);

-- The policy settings already recorded are each a version, in from-date order.
INSERT INTO sheet_policy_version (sheet_id, number, setting_key, from_date)
    SELECT sheet_id, ROW_NUMBER() OVER (PARTITION BY sheet_id ORDER BY from_date NULLS FIRST, setting_key),
           setting_key, from_date
    FROM sheet_setting
    WHERE setting_key IN ('rounding', 'floor', 'cap', 'terms', 'late-pct', 'clerk-limit');

CREATE TRIGGER journal_sheet_policy_version AFTER INSERT, UPDATE, DELETE ON sheet_policy_version FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
