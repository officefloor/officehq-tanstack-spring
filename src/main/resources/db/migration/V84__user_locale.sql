-- Each user's locale, by the name they sign in with. A user with no row has the default, en.
CREATE TABLE user_locale (
    user_name VARCHAR(200) NOT NULL PRIMARY KEY,
    locale    VARCHAR(10) NOT NULL
);
