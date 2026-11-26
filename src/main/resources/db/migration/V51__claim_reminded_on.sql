-- An OPEN or PENDING claim can be reminded once per sheet-today: the last day a reminder was written, or none.
ALTER TABLE claim ADD COLUMN reminded_on DATE;
