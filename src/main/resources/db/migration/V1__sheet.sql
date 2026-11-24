-- A sheet: everything else in the app is kept per sheet. A row is created the first time its id
-- is loaded; a sheet that has never been loaded starts empty.
CREATE TABLE sheet (
    id         VARCHAR(100) PRIMARY KEY,
    created_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMP    NOT NULL
);
