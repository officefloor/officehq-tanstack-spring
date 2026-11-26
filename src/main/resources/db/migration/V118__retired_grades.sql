-- The sheet's retired grades (none: none retired): a comma separated list. A retired grade may not be
-- chosen for a new person or in an edit; people already on it keep it.
ALTER TABLE sheet ADD COLUMN retired_grades VARCHAR(20);
