-- An OPEN or PENDING claim can be reminded once per sheet-today: the last sheet-today a reminder
-- was written for it. Null when never reminded.
ALTER TABLE claim ADD COLUMN reminded_on DATE;
