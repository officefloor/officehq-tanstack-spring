-- The sheet's every stored row (every table kept per sheet) as it stood when its today moved, so the
-- whole screen can be shown as of a past date.
ALTER TABLE sheet_history ADD COLUMN tables CLOB;
