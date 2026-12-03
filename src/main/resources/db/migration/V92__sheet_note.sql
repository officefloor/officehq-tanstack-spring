-- The sheet's notes: a text, who added it and the sheet's today when it was added.
CREATE TABLE sheet_note (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    note_day  DATE          NOT NULL,
    added_by  VARCHAR(200)  NOT NULL,
    note_text VARCHAR(4000) NOT NULL
);
