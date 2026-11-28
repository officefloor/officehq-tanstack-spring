-- A person's tags: lower-case, sorted, comma separated (none: no tags).
ALTER TABLE person ADD COLUMN tags VARCHAR(1000);
