-- Each user's locale: how the screen shows them figures. A user with no row reads as 'en'.
CREATE TABLE user_locale (
    user_name VARCHAR(100) NOT NULL PRIMARY KEY,
    locale    VARCHAR(10)  NOT NULL
);

-- A rate may be any non-negative figure with two decimals, as wide as an amount (it was capped at
-- 999.99).
ALTER TABLE rate ALTER COLUMN pct DECIMAL(14, 2) NOT NULL;
ALTER TABLE rate_version ALTER COLUMN pct DECIMAL(14, 2) NOT NULL;
ALTER TABLE rate_log ALTER COLUMN pct DECIMAL(14, 2) NOT NULL;
