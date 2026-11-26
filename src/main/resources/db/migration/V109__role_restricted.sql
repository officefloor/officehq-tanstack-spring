-- A fourth role, restricted: sees on the people list only the people of the crews they lead or
-- belong to, and themselves. The role check is widened by rebuilding the table (the V40 check
-- constraint is unnamed).
CREATE TABLE sheet_role_v109 (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(100) NOT NULL,
    role      VARCHAR(20)  NOT NULL CHECK (role IN ('clerk', 'steward', 'viewer', 'restricted')),
    CONSTRAINT sheet_role_user_key UNIQUE (sheet_id, user_name)
);
INSERT INTO sheet_role_v109 (sheet_id, user_name, role) SELECT sheet_id, user_name, role FROM sheet_role;
DROP TABLE sheet_role;
ALTER TABLE sheet_role_v109 RENAME TO sheet_role;
