-- A sheet made as a clone remembers the sheet it was cloned from: a grade with no rate in force on the
-- sheet nor on its parents falls back to that sheet's rates (and on up its parents and source).
ALTER TABLE sheet ADD COLUMN cloned_from VARCHAR(100);
