-- A steward's delegation of the steward role to a user, from a date to a date (inclusive), by the
-- sheet's today; the id gives the order they were made.
CREATE TABLE steward_delegation (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name    VARCHAR(200) NOT NULL,
    delegated_by VARCHAR(200) NOT NULL,
    from_date    DATE         NOT NULL,
    to_date      DATE         NOT NULL
);
CREATE INDEX steward_delegation_sheet ON steward_delegation (sheet_id, user_name);
