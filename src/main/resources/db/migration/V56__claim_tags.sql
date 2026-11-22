-- A claim's tags: trimmed, lower case, without repeats, sorted and comma separated; null for none.
ALTER TABLE claim ADD COLUMN tags VARCHAR(1000);

-- Every tag ever used on a sheet's claims, kept even once no claim carries it, each at most once.
CREATE TABLE sheet_tag (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    tag      VARCHAR(1000) NOT NULL,
    CONSTRAINT sheet_tag_unique UNIQUE (sheet_id, tag)
);
