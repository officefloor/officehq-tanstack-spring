-- The policy settings (rounding, floor, cap, terms, late percent, clerk limit) are versioned together:
-- every change to one of them is a new policy version, numbered from 1 per sheet in the order made,
-- with the from-date the change was saved from (none: in force on every date).
CREATE TABLE policy_version (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(100) NOT NULL REFERENCES sheet (id),
    version_no   INT          NOT NULL,
    setting_key  VARCHAR(30)  NOT NULL,
    from_date    DATE,
    CONSTRAINT policy_version_unique UNIQUE (sheet_id, version_no)
);
