-- Each user's locale: how the screen shows them figures. A user with no row is under 'en'.
CREATE TABLE user_locale (
    user_name  VARCHAR(100) PRIMARY KEY,
    locale     VARCHAR(10)  NOT NULL
);
