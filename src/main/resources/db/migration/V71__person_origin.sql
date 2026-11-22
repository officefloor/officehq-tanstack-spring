-- The sheet a transferred person came from (their most recent transfer); null for anyone else.
ALTER TABLE person ADD COLUMN origin_sheet VARCHAR(100);
