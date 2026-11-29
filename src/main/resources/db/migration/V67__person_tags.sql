-- A person's tags: trimmed, lower-cased, repeats dropped, sorted and joined by commas ('' : none). A claim counts
-- in a tag's total when it or its person carries the tag. A tag a person carries is kept among the sheet's tags.
ALTER TABLE person ADD COLUMN tags VARCHAR(1000) DEFAULT '' NOT NULL;
