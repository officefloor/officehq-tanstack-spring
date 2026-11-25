-- A sheet's "today": the date every date-dependent decision and default date on the sheet uses,
-- in place of the real clock. It starts as the real date the sheet is first loaded.
ALTER TABLE sheet ADD COLUMN today DATE DEFAULT CURRENT_DATE NOT NULL;
