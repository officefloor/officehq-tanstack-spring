-- Each signed-in user's own preferences, kept across sheets: the locale figures are shown in
-- ('en' or 'de'; a user with no row is 'en').
CREATE TABLE user_pref (
    user_name VARCHAR(100) PRIMARY KEY,
    locale VARCHAR(10) NOT NULL
);
