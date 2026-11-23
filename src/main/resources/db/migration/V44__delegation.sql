-- A steward's delegation of the steward role to a user name for a from-date to a to-date,
-- inclusive: while the sheet's today is inside the range the user acts as a steward, and the
-- audit lines of the user's changes then end with for=<the steward who delegated>.
CREATE TABLE sheet_delegation (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(200) NOT NULL,
    steward   VARCHAR(200) NOT NULL,
    from_date DATE         NOT NULL,
    to_date   DATE         NOT NULL
);
CREATE INDEX sheet_delegation_sheet_user ON sheet_delegation (sheet_id, user_name);
