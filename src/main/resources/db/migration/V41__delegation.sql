-- A steward's delegation of the steward role to a user name, from a date to a date (inclusive), by
-- the sheet's today. One row per delegation, in the order made.
CREATE TABLE delegation (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name  VARCHAR(200) NOT NULL,
    by_user    VARCHAR(200) NOT NULL,
    from_date  DATE         NOT NULL,
    to_date    DATE         NOT NULL,
    CONSTRAINT delegation_range CHECK (to_date >= from_date)
);
CREATE INDEX delegation_sheet ON delegation (sheet_id, user_name);
