-- The parent sheet (none: no parent): a grade with no rate in force on a date on this sheet takes
-- the parent's rate for it, then the parent's parent's, up to three levels up; not dated.
ALTER TABLE sheet ADD COLUMN parent_id VARCHAR(100);
