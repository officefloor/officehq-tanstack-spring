-- A statement carried to a person by a merge or a transfer (taken for the person merged into them):
-- it counts among their statements, but their last statement is their own last one, or, having none
-- of their own, the last one carried.
ALTER TABLE statement ADD COLUMN carried BOOLEAN DEFAULT FALSE NOT NULL;
