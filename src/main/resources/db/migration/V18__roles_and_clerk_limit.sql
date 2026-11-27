-- A sheet's roles: a user name given a role on the sheet, clerk or steward. A name with no row is a
-- clerk. Setting a name's role again replaces it.
CREATE TABLE sheet_role (
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(100) NOT NULL,
    role      VARCHAR(20)  NOT NULL CHECK (role IN ('clerk', 'steward')),
    CONSTRAINT sheet_role_pk PRIMARY KEY (sheet_id, user_name)
);
-- The sheet's clerk limit: a clerk can settle a claim only when its due is at or below it (a due of
-- n/a is within any limit). None means no limit.
ALTER TABLE sheet ADD COLUMN clerk_limit DECIMAL(19, 2);
