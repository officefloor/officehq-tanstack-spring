-- A role assigned to a user name on a sheet: clerk or steward. A name with no row is a clerk.
CREATE TABLE sheet_role (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(100) NOT NULL,
    role      VARCHAR(20)  NOT NULL,
    CONSTRAINT sheet_role_check CHECK (role IN ('clerk', 'steward'))
);
CREATE UNIQUE INDEX sheet_role_sheet_user_uq ON sheet_role (sheet_id, user_name);

-- The sheet's clerk limit: the highest due a clerk may settle. Null means no limit.
ALTER TABLE sheet ADD COLUMN clerk_limit DECIMAL(14, 2);
