-- A sheet: everything else in the app is kept per sheet. A row is created the first time its id is
-- loaded, so a never-loaded id starts empty.
CREATE TABLE sheet (
    id         VARCHAR(100) PRIMARY KEY,
    created_at TIMESTAMP    NOT NULL
);
