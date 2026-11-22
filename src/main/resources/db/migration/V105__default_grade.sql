-- The sheet's default grade (blank: A), not dated: the grade the quick-add bar gives a new person
-- and an imported line with a blank grade takes. Changing it changes no one.
ALTER TABLE sheet ADD COLUMN default_grade VARCHAR(1);
