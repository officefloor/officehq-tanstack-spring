-- A statement that came to its person with a merge or a transfer (taken for the person merged into
-- them): it counts among their statements, but their last statement is their own last one when
-- they have one, and only otherwise the last of those they took in.
ALTER TABLE statement ADD COLUMN inherited BOOLEAN DEFAULT FALSE NOT NULL;
