-- The sheet's terms: a number of days. A claim's due-by is its date plus the terms; an OPEN claim is
-- overdue once its due-by is before the sheet's today.
ALTER TABLE sheet ADD COLUMN terms_days INTEGER DEFAULT 14 NOT NULL;
