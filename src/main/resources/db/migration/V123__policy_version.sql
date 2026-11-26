-- The policy settings (the rounding mode, the floor, the cap, the terms, the late percent and the
-- clerk limit) are versioned together: every change to one of them is a new policy version of the
-- sheet, numbered from 1 in the order made. A version keeps the key it changed and the from-date
-- the change took (none: it counts on every date). The values recorded before versions were kept
-- are carried over as versions, one each, in the order they were recorded.
CREATE TABLE policy_version (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(255) NOT NULL REFERENCES sheet (id),
    number      INT          NOT NULL,
    setting_key VARCHAR(40)  NOT NULL,
    from_date   DATE,
    CONSTRAINT policy_version_unique UNIQUE (sheet_id, number)
);
INSERT INTO policy_version (sheet_id, number, setting_key, from_date)
    SELECT sheet_id, ROW_NUMBER() OVER (PARTITION BY sheet_id ORDER BY id), setting_key, from_date
    FROM setting_value
    WHERE setting_key IN ('rounding', 'floor', 'cap', 'terms', 'late-pct', 'clerk-limit');
