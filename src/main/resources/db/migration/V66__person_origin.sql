-- The sheet a transferred person came from; none for anyone added on the sheet itself.
ALTER TABLE person ADD COLUMN origin_sheet VARCHAR(255);
