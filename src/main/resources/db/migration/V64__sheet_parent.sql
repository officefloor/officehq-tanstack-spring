-- A sheet may name a parent sheet (setting key "parent", not dated): its value is a sheet id, up to 100 characters.
ALTER TABLE sheet_setting ALTER COLUMN setting_value VARCHAR(100);
