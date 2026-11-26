-- The maximum of open claims per person (none: no maximum; not dated): opening a claim is refused when
-- its person already has that many OPEN or PENDING claims.
ALTER TABLE sheet ADD COLUMN max_open INTEGER;
