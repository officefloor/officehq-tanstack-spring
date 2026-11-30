-- The parent sheet: when a grade has no rate in force on a date on this sheet, the parent's rate for
-- that grade and date is used (then its parent's, up to three levels up). Null (blank): none. Not dated.
ALTER TABLE sheet ADD COLUMN parent_id VARCHAR(255);
