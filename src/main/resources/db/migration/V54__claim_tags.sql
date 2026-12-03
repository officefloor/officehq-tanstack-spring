-- A claim's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null when none.
ALTER TABLE claim ADD COLUMN tags VARCHAR(4000);
-- Every tag ever used on a sheet's claims, once per sheet: the sheet shows a due-total for each.
CREATE TABLE sheet_tag (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    tag      VARCHAR(1000) NOT NULL,
    CONSTRAINT sheet_tag_once UNIQUE (sheet_id, tag)
);
