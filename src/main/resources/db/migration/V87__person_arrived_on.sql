-- The sheet's today when a transferred person arrived on the sheet; none for anyone added on the
-- sheet itself (or merged into by a transfer).
ALTER TABLE person ADD COLUMN arrived_on DATE;
