-- The people-list columns each signed-in name has switched off on a sheet (a screen preference):
-- one row per hidden column; every column is shown when there are none.
CREATE TABLE user_hidden_column (
    sheet_id    VARCHAR(100) NOT NULL,
    user_name   VARCHAR(100) NOT NULL,
    column_key  VARCHAR(40)  NOT NULL,
    PRIMARY KEY (sheet_id, user_name, column_key)
);
