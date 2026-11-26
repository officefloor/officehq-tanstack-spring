-- The sheet this one was cloned from (none: not a clone): a grade with no rate in force on a date
-- on this sheet nor on its parents takes the source's rate (then the source's parents', then its
-- own source's, and so on).
ALTER TABLE sheet ADD COLUMN cloned_from VARCHAR(100);
