-- A sheet's notes: trimmed one-line text, who added it and the sheet's today when it was added.
CREATE TABLE sheet_note (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    added_on   DATE NOT NULL,
    added_by   VARCHAR(100) NOT NULL,
    text       VARCHAR(500) NOT NULL
);
