-- The sheet's terms: a number of days (0 or more). A claim's due-by is its date plus the terms;
-- an OPEN claim whose due-by is before the sheet's today is overdue. It starts at 14.
ALTER TABLE sheet ADD COLUMN terms INT DEFAULT 14 NOT NULL;
