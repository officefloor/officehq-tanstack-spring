-- Grace days (blank: off): when the sheet's today changes, every open period whose to-date plus
-- the grace days is before the new today is closed.
ALTER TABLE sheet ADD COLUMN grace_days INT;
