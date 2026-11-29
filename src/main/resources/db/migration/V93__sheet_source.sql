-- The sheet a clone was cloned from: when a grade has no rate in force on a date on the clone nor on its parents, the
-- source's rate is used (and so on up the source's parents and its own source). Like sheet_parent it has no sheet_id
-- column, so it is not part of a sheet's history: it says how sheets stand to each other.
CREATE TABLE sheet_source (
    clone_id  VARCHAR(200) PRIMARY KEY,
    source_id VARCHAR(200) NOT NULL
);
