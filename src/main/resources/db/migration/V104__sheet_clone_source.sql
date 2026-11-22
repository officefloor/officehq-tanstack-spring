-- The sheet a clone was cloned from (null: not a clone): a grade with no rate in force on a date on
-- the sheet nor on its parents uses the source's.
ALTER TABLE sheet ADD COLUMN clone_source_id VARCHAR(100);
