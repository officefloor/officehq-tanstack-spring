-- The sheet's grace days (a whole number; null: off, not dated). When the sheet's today changes, each
-- open period whose to-date plus the grace days is before the new today is closed automatically.
ALTER TABLE sheet ADD COLUMN grace_days INT;
