-- A sheet's roles: a user name given a role on the sheet. Any name without a row is a clerk.
CREATE TABLE sheet_role (
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(200) NOT NULL,
    role      VARCHAR(20)  NOT NULL,
    CONSTRAINT sheet_role_pk PRIMARY KEY (sheet_id, user_name),
    CONSTRAINT sheet_role_value CHECK (role IN ('clerk', 'steward'))
);
-- The sheet's clerk limit: a clerk settles a claim only when its due is at or below it. NULL: no limit.
ALTER TABLE sheet ADD COLUMN clerk_limit DECIMAL(14, 2);
