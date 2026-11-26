-- The sheet's default grade (none: A; not dated): the grade the quick-add bar gives a new person,
-- and the grade an import line with a blank grade takes.
ALTER TABLE sheet ADD COLUMN default_grade VARCHAR(1);
