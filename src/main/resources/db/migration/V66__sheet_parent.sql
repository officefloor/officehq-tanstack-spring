-- A sheet's parent sheet (not dated): a grade with no rate in force on a date on the child takes
-- the parent's rate for that date, then the parent's parent's, up to three levels up. Kept apart from
-- the sheet's own row (and with no sheet_id column), so the link is not part of the sheet's kept
-- state: a sheet shown as of a past date still names its parent.
CREATE TABLE sheet_parent (
    child_sheet VARCHAR(200) PRIMARY KEY,
    parent_sheet VARCHAR(200) NOT NULL
);
