-- The most OPEN or PENDING claims a person may hold (blank: none), not dated: opening a claim is
-- refused when its person already holds that many.
ALTER TABLE sheet ADD COLUMN max_open INT;
