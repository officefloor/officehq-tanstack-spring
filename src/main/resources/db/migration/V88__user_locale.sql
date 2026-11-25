-- Each user's locale (how figures are shown to them): one row per user who has chosen one; none: en.
CREATE TABLE user_locale (
    user_name  VARCHAR(100) PRIMARY KEY,
    locale     VARCHAR(10)  NOT NULL
);
