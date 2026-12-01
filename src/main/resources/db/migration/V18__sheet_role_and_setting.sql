-- Each sheet's roles: a user name is a clerk unless given another role here (clerk or steward).
CREATE TABLE sheet_role (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(200) NOT NULL,
    role      VARCHAR(20)  NOT NULL,
    CHECK (role IN ('clerk', 'steward'))
);
CREATE UNIQUE INDEX sheet_role_user ON sheet_role (sheet_id, user_name);

-- The sheet's clerk limit (two decimals): a clerk settles only a claim whose due is at or below
-- it. Null: no limit.
ALTER TABLE sheet ADD COLUMN clerk_limit DECIMAL(17, 2);
