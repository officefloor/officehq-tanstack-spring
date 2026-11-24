-- Each user's choice of people-list columns: one row per column the user has switched off. A user
-- with no rows sees every column.
CREATE TABLE user_hidden_column (
    user_name VARCHAR(100) NOT NULL,
    col       VARCHAR(40)  NOT NULL,
    PRIMARY KEY (user_name, col)
);
