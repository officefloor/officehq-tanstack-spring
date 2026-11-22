-- A statement carried to a person from one merged or transferred into them: it counts among their
-- statements, but their own last statement stays their last (a carried one is last only when they
-- have none of their own).
ALTER TABLE statement ADD COLUMN carried BOOLEAN DEFAULT FALSE NOT NULL;
