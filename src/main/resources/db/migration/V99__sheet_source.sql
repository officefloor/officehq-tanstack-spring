-- The sheet a sheet was cloned from (not dated). Kept apart from the sheet's own row and referencing no
-- sheet, as sheet_parent is, so it is not part of the sheet's history. A grade with no rate in force on
-- a date on the sheet nor on its parents takes the source's (and so on up its parents and source).
CREATE TABLE sheet_source (
    sheet_ref  VARCHAR(100) NOT NULL PRIMARY KEY,
    source_ref VARCHAR(100) NOT NULL
);
