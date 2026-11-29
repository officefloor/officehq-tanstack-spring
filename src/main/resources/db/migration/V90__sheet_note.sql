-- A note on a sheet: its text, the user who added it and the sheet's today when it was added. Listed newest first.
CREATE TABLE sheet_note (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    added_on  DATE         NOT NULL,
    added_by  VARCHAR(200) NOT NULL,
    text      VARCHAR(1000) NOT NULL
);
CREATE INDEX sheet_note_sheet ON sheet_note (sheet_id, id);
