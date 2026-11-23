-- The sheet's parent sheet (null: none), not dated: a grade with no rate in force on a date on this
-- sheet takes the parent's rate (then the parent's parent, up to three levels up).
ALTER TABLE sheet ADD COLUMN parent_id VARCHAR(255);
