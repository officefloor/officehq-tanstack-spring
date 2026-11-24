-- The sheet's policy versions: every change to a policy setting (rounding, floor, cap, terms,
-- late-pct, clerk-limit) is a new version, numbered from 1 in the order made. A version holds the
-- from-date the change was made from; a null from-date counts always.
CREATE TABLE policy_version (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200) NOT NULL REFERENCES sheet (id),
    version_no  INT          NOT NULL,
    setting_key VARCHAR(100) NOT NULL,
    from_date   DATE,
    CONSTRAINT policy_version_sheet_number UNIQUE (sheet_id, version_no)
);

-- The policy settings already recorded each start as a version, in the order they were recorded.
INSERT INTO policy_version (sheet_id, version_no, setting_key, from_date)
SELECT sheet_id,
       ROW_NUMBER() OVER (PARTITION BY sheet_id ORDER BY id),
       setting_key,
       from_date
FROM sheet_setting
WHERE setting_key IN ('rounding', 'floor', 'cap', 'terms', 'late-pct', 'clerk-limit');
