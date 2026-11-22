-- Each signed-in user's choice of which people-list columns their screen shows, per sheet. A user
-- with no row shows every column. `hidden` is the switched-off column ids, comma separated.
CREATE TABLE user_columns (
    sheet_id   VARCHAR(100)  NOT NULL,
    user_name  VARCHAR(100)  NOT NULL,
    hidden     VARCHAR(1000) NOT NULL,
    CONSTRAINT user_columns_pk PRIMARY KEY (sheet_id, user_name)
);
