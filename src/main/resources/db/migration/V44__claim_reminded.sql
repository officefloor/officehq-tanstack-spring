-- An OPEN or PENDING claim can be reminded once per sheet-today: reminded_on is the last day a reminder was written
-- (the sheet's today then). NULL: never reminded.
ALTER TABLE claim ADD COLUMN reminded_on DATE;
