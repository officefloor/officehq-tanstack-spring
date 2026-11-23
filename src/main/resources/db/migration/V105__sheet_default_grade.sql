-- The sheet's default grade (A, B or C; null: blank, which means A), not dated: the quick-add bar
-- gives a new person it, and an import line with a blank grade uses it. Changing it changes no one.
ALTER TABLE sheet ADD COLUMN default_grade VARCHAR(1);
