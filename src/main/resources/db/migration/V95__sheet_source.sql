-- The sheet a sheet was cloned from: a grade with no rate in force on a date on the sheet nor on
-- its parents takes the source's rate (then the source's parents', then its own source's, and so
-- on). Like sheet_parent, the link is between sheets and carries no sheet_id.
CREATE TABLE sheet_source (
    child_id  VARCHAR(200) PRIMARY KEY REFERENCES sheet (id),
    source_id VARCHAR(200) NOT NULL REFERENCES sheet (id)
);
