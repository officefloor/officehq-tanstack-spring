-- A user's role on a sheet: clerk (the default for any name with no row) or steward.
CREATE TABLE sheet_role (
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(200) NOT NULL,
    role      VARCHAR(20)  NOT NULL CHECK (role IN ('clerk', 'steward')),
    PRIMARY KEY (sheet_id, user_name)
);
-- The most a clerk may settle a claim's due for; null: no limit.
ALTER TABLE sheet ADD COLUMN clerk_limit DECIMAL(19, 2) CHECK (clerk_limit >= 0);
