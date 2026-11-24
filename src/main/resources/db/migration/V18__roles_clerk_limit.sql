-- The sheet's clerk limit: the highest due a clerk may settle (two decimals); NULL means no limit.
ALTER TABLE sheet ADD COLUMN clerk_limit DECIMAL(14, 2);

-- The role a user name has on a sheet. A name with no row is a clerk.
CREATE TABLE sheet_role (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(100) NOT NULL,
    role      VARCHAR(20)  NOT NULL,
    CONSTRAINT sheet_role_role CHECK (role IN ('clerk', 'steward')),
    CONSTRAINT sheet_role_user UNIQUE (sheet_id, user_name)
);
