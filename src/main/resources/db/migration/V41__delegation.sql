-- A steward's delegation of the steward role to a user for a from-date to a to-date, inclusive, by
-- the sheet's today. While the sheet's today is inside the range the user acts as a steward, and
-- the audit lines of the changes they make name the steward who delegated (for=).
CREATE TABLE delegation (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    steward    VARCHAR(100) NOT NULL,
    user_name  VARCHAR(100) NOT NULL,
    from_date  DATE         NOT NULL,
    to_date    DATE         NOT NULL,
    CONSTRAINT delegation_range CHECK (to_date >= from_date)
);
CREATE INDEX delegation_sheet_user ON delegation (sheet_id, user_name);
