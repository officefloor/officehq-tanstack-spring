-- A steward's delegation of the steward role to a user, from a from-date to a to-date, both
-- inclusive, by the sheet's today. The id orders delegations by when they were given.
CREATE TABLE delegation (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name  VARCHAR(100) NOT NULL,
    from_date  DATE         NOT NULL,
    to_date    DATE         NOT NULL,
    steward    VARCHAR(100) NOT NULL
);
CREATE INDEX delegation_sheet_user ON delegation (sheet_id, user_name);
