-- Every row kept for the sheet as it stood at the end of the snapshot's day, table by table (JSON),
-- so the whole screen can be shown as of a past date.
ALTER TABLE sheet_snapshot ADD COLUMN tables CLOB;
