-- Each signed-in name's chosen locale (how figures are shown to that user); 'en' when absent.
CREATE TABLE user_locale (
    user_name VARCHAR(100) PRIMARY KEY,
    locale    VARCHAR(10)  NOT NULL
);
