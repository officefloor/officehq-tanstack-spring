-- Every row the sheet keeps, table by table (as JSON, see AsOfTables), as it stood at the end of
-- the today the history row was taken for: the screen's as-of view reads the whole sheet from it.
ALTER TABLE sheet_history ADD COLUMN tables_state CLOB;
