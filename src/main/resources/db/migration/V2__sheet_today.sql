-- The sheet's own "today": every date-dependent decision and every default date on the sheet uses
-- it, never the real clock. A sheet starts on the real date of the day it was first loaded.
ALTER TABLE sheet ADD COLUMN today DATE DEFAULT CURRENT_DATE NOT NULL;
