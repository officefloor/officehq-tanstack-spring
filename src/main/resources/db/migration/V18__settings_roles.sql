-- A sheet's settings: one value per key (NULL: the setting is blank, e.g. no clerk limit).
CREATE TABLE sheet_setting (
    sheet_id      VARCHAR(200) NOT NULL REFERENCES sheet (id),
    setting_key   VARCHAR(50)  NOT NULL,
    setting_value VARCHAR(200),
    PRIMARY KEY (sheet_id, setting_key)
);

-- The role a sheet assigns to a user name. A name with no row is a clerk.
CREATE TABLE sheet_role (
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    user_name VARCHAR(200) NOT NULL,
    role      VARCHAR(20)  NOT NULL CHECK (role IN ('clerk', 'steward')),
    PRIMARY KEY (sheet_id, user_name)
);
