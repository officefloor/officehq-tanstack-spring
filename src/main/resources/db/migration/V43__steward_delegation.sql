-- A steward's delegation of the steward role to a user for a from-date and a to-date, inclusive.
CREATE TABLE steward_delegation (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name  VARCHAR(200) NOT NULL,
    steward    VARCHAR(200) NOT NULL,
    from_date  DATE         NOT NULL,
    to_date    DATE         NOT NULL
);
CREATE INDEX steward_delegation_sheet ON steward_delegation (sheet_id, user_name);
