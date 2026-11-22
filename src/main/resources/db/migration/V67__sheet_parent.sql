-- The parent sheet (blank: none), not dated: a grade with no rate in force on a date uses the parent's.
ALTER TABLE sheet ADD COLUMN parent_id VARCHAR(100);
