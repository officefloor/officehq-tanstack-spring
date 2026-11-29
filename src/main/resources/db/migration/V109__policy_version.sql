-- The policy settings (the rounding mode, the floor, the cap, the terms, the late percent and the clerk limit) are
-- versioned together: every change to one of them is a new version of the sheet's policy, numbered from 1 in the order
-- made. from_date: the from-date the change was recorded from; NULL: none (the version counts on every date).
CREATE TABLE policy_version (
    sheet_id    VARCHAR(200) NOT NULL REFERENCES sheet (id),
    number      INT          NOT NULL,
    setting_key VARCHAR(50)  NOT NULL,
    from_date   DATE,
    PRIMARY KEY (sheet_id, number)
);

-- The changes recorded before policies were versioned, one version each, in from-date order (a value in force from the
-- beginning has no from-date).
INSERT INTO policy_version (sheet_id, number, setting_key, from_date)
    SELECT sheet_id,
           ROW_NUMBER() OVER (PARTITION BY sheet_id ORDER BY from_date, setting_key),
           setting_key,
           CASE WHEN from_date = DATE '0001-01-01' THEN NULL ELSE from_date END
    FROM sheet_setting_dated
    WHERE setting_key IN ('rounding', 'floor', 'cap', 'terms', 'late-pct', 'clerk-limit');
