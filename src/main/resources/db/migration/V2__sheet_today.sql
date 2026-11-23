-- Each sheet has its own "today": every date decision and default date in the sheet uses it, never
-- the real clock. It starts as the real date when the sheet is created and is changed on screen.
ALTER TABLE sheet ADD COLUMN today DATE;
UPDATE sheet SET today = CAST(created_at AS DATE) WHERE today IS NULL;
ALTER TABLE sheet ALTER COLUMN today SET NOT NULL;
