-- A claim's tags: trimmed, lower-cased, repeats dropped, sorted and joined by commas ('' : none).
ALTER TABLE claim ADD COLUMN tags VARCHAR(1000) DEFAULT '' NOT NULL;

-- Every tag ever used on a sheet: kept once a claim has carried it, whatever later happens to that claim.
CREATE TABLE sheet_tag (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    tag      VARCHAR(1000) NOT NULL,
    CONSTRAINT sheet_tag_unique UNIQUE (sheet_id, tag)
);
