-- Grace days: when the sheet's today is changed, every open period whose to-date plus this many days
-- is before the new today is closed. Null (blank): off. Not dated.
ALTER TABLE sheet ADD COLUMN grace_days INTEGER;
