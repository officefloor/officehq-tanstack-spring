-- A sheet's parent sheet: the sheet whose rates it falls back on when a grade has no rate in force on a date on it.
-- Not part of the sheet's history (it has no sheet_id column, so a screen shown as of a past date keeps it): it says
-- how sheets stand to each other, not what was on a sheet on a day.
CREATE TABLE sheet_parent (
    child_id  VARCHAR(200) PRIMARY KEY,
    parent_id VARCHAR(200) NOT NULL
);
