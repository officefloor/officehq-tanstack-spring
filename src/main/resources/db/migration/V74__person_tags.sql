-- A person's tags: trimmed, lower-cased, without repeats, sorted and comma separated; '' when none.
-- A claim counts in a tag's due-total when the claim or its person carries the tag.
ALTER TABLE person ADD COLUMN tags VARCHAR(1000) DEFAULT '' NOT NULL;
