-- The sheet a sheet was cloned from (null: it was not made by a clone). A grade with no rate in force
-- on the sheet nor its parents falls back on that sheet's rates (and so on up its parents and source).
ALTER TABLE sheet ADD COLUMN cloned_from VARCHAR(200);
