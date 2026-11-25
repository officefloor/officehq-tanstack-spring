-- A steward's delegation of the steward role to a user, from a from-date to a to-date, inclusive.
CREATE TABLE delegation (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name  VARCHAR(100) NOT NULL,
    delegator  VARCHAR(100) NOT NULL,
    from_date  DATE         NOT NULL,
    to_date    DATE         NOT NULL
);
CREATE INDEX delegation_sheet_user ON delegation (sheet_id, user_name);
