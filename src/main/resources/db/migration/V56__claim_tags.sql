-- A claim's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null when it has none.
ALTER TABLE claim ADD COLUMN tags VARCHAR(1000);

-- Every tag ever used on a sheet, each once; kept when no claim carries it any more.
CREATE TABLE sheet_tag (
    sheet_id VARCHAR(200) NOT NULL,
    tag      VARCHAR(1000) NOT NULL,
    CONSTRAINT sheet_tag_pk PRIMARY KEY (sheet_id, tag)
);
