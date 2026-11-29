-- Each sheet has its own "today": every date decision and default date in the app uses it,
-- never the real clock. It starts as the real date when the sheet is first started.
ALTER TABLE sheet ADD COLUMN today_date DATE;
UPDATE sheet SET today_date = CAST(created_at AS DATE) WHERE today_date IS NULL;
ALTER TABLE sheet ALTER COLUMN today_date SET NOT NULL;
