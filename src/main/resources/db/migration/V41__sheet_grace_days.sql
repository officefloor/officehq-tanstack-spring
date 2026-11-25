-- Grace days (none: off): when the sheet's today changes, an open period whose to-date plus this
-- many days is before the new today is closed automatically.
ALTER TABLE sheet ADD COLUMN grace_days INTEGER;
