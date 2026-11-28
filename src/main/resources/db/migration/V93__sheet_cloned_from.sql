-- A cloned sheet remembers the sheet it was cloned from (none: not a clone). A grade with no rate in
-- force on the sheet nor up its parents takes the source's (and so on up the source's parents and source).
ALTER TABLE sheet ADD COLUMN cloned_from VARCHAR(100);
