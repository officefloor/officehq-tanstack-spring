-- Each sheet has its own "today": every date decision and every default date uses it, never the
-- real clock. It starts as the real date on the day the sheet is first loaded.
ALTER TABLE sheet ADD COLUMN today DATE;
UPDATE sheet SET today = CAST(created_at AS DATE) WHERE today IS NULL;
ALTER TABLE sheet ALTER COLUMN today SET NOT NULL;
