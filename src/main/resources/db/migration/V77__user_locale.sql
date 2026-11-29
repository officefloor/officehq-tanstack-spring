-- Each signed-in user's display locale (how figures are shown to them); en unless chosen.
CREATE TABLE user_locale (
    user_name VARCHAR(200) PRIMARY KEY,
    locale    VARCHAR(10)  NOT NULL
);
