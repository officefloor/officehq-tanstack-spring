-- A claim's tags: trimmed, lower-cased, repeats dropped, sorted and comma-separated; none when it has none.
ALTER TABLE claim ADD COLUMN tags VARCHAR(1000);

-- Every tag ever used on a sheet's claims, each once: the sheet shows a due-total for each of them.
CREATE TABLE sheet_tag (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    tag       VARCHAR(200) NOT NULL,
    CONSTRAINT sheet_tag_once UNIQUE (sheet_id, tag)
);
CREATE INDEX sheet_tag_sheet ON sheet_tag (sheet_id);
