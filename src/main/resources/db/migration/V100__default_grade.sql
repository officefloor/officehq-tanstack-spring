-- The sheet's default grade (not dated): the grade quick-add gives a new person, and the grade an
-- import line with a blank grade takes; null: A.
ALTER TABLE sheet ADD COLUMN default_grade VARCHAR(1);
