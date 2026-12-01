-- A sheet: everything else in the app is kept per sheet. A sheet row is made the first time its
-- id is loaded.
CREATE TABLE sheet (
    id         VARCHAR(200) PRIMARY KEY,
    created_at TIMESTAMP    NOT NULL
);
