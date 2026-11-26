-- The sheet's today on which a transferred person arrived; null for anyone not transferred in.
ALTER TABLE person ADD COLUMN arrived_on DATE;
