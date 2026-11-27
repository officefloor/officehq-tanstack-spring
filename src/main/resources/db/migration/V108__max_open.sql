-- The sheet's maximum of OPEN or PENDING claims per person (whole number; null: none; not dated).
ALTER TABLE sheet ADD COLUMN max_open INT;
