-- Each signed-in user's locale, kept per user (not per sheet). A user with no row reads as 'en'.
CREATE TABLE user_locale (
    user_name  VARCHAR(100) NOT NULL PRIMARY KEY,
    locale     VARCHAR(10)  NOT NULL
);
