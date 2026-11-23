-- The sheet this sheet was cloned from (null: not a clone). A grade with no rate in force on a date
-- on this sheet nor on its parents takes the source's rate (then up the source's parents and source).
ALTER TABLE sheet ADD COLUMN cloned_from VARCHAR(255);
