-- A claim may carry tags: kept trimmed, lower-cased, without repeats and sorted, comma separated
-- (no spaces); none when not given.
ALTER TABLE claim ADD COLUMN tags VARCHAR(2000);

-- Every tag ever used on a sheet, once each: the sheet shows a due-total for each of them.
CREATE TABLE sheet_tag (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    name     VARCHAR(2000) NOT NULL,
    CONSTRAINT sheet_tag_unique UNIQUE (sheet_id, name)
);
