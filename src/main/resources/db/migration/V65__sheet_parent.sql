-- A sheet's parent sheet (not dated): a grade with no rate in force on a date on the sheet takes
-- the parent's rate (then the parent's parent, up to three levels up). The link is between sheets,
-- not part of either sheet's own state, so it carries no sheet_id: an as-of view shows it as it is now.
CREATE TABLE sheet_parent (
    child_id  VARCHAR(200) PRIMARY KEY REFERENCES sheet (id),
    parent_id VARCHAR(200) NOT NULL REFERENCES sheet (id)
);
