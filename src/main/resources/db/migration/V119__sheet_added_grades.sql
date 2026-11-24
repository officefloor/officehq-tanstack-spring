-- The grades added on the sheet beyond A, B and C (comma separated, in the order added; null:
-- none). Each is a code of one to three capital letters. Retired grades may now include them.
ALTER TABLE sheet ADD COLUMN added_grades VARCHAR(4000);
ALTER TABLE sheet ALTER COLUMN retired_grades SET DATA TYPE VARCHAR(4000);
-- A grade code is now up to three letters wherever a grade is kept.
ALTER TABLE person ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE person_grade ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE rate ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE sheet ALTER COLUMN default_grade SET DATA TYPE VARCHAR(3);
