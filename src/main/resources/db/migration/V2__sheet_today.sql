-- Each sheet's own "today": every date-dependent decision and default date in the app uses it,
-- never the real clock. A sheet starts with the real date when it is first loaded.
ALTER TABLE sheet ADD COLUMN today DATE DEFAULT CURRENT_DATE NOT NULL;
