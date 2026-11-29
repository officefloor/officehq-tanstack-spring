-- The people-list columns each signed-in user has switched off on their screen (display only); every column shows unless listed.
CREATE TABLE user_hidden_column (
    user_name  VARCHAR(200) NOT NULL,
    column_key VARCHAR(40)  NOT NULL,
    PRIMARY KEY (user_name, column_key)
);
