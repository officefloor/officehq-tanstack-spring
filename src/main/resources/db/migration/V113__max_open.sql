-- The most OPEN or PENDING claims a person may hold at once (null: none), not dated: opening a
-- claim (alone, in bulk or by a paste) is refused when its person already holds that many.
ALTER TABLE sheet ADD COLUMN max_open INTEGER;
