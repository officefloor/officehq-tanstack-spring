-- The grades retired on the sheet (comma separated, in the order retired; null: none). A retired
-- grade cannot be chosen for a new person nor given in an edit; people already on it keep it.
ALTER TABLE sheet ADD COLUMN retired_grades VARCHAR(20);
