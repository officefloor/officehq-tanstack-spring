-- The sheet's today on the day a transferred person arrived on their sheet (null for anyone never transferred).
ALTER TABLE person ADD COLUMN arrived_on DATE;
