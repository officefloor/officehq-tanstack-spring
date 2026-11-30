-- Each user's locale (how figures are shown to them): 'en' unless they chose another. Kept per user,
-- across every sheet.
CREATE TABLE user_locale (
    user_name VARCHAR(200) NOT NULL PRIMARY KEY,
    locale VARCHAR(10) NOT NULL
);
