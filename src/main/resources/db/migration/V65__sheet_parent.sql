-- A sheet's parent sheet (not dated). Kept apart from the sheet's own row and referencing no sheet,
-- so it is not part of the sheet's history: the as-of view shows the parent as it is now.
CREATE TABLE sheet_parent (
    sheet_ref  VARCHAR(100) NOT NULL PRIMARY KEY,
    parent_ref VARCHAR(100)
);
