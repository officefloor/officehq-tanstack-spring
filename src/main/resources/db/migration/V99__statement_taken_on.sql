-- The sheet's today when a statement was taken. A statement taken as of an earlier date is stated on
-- that date but taken on this one; the person's statements are listed oldest first by it. Those
-- taken before this column existed were taken on the day they are stated on.
ALTER TABLE statement ADD COLUMN taken_on DATE;
UPDATE statement SET taken_on = stated_on;
