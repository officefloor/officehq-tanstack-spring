-- The sheet a transferred person came from (null for anyone never transferred).
ALTER TABLE person ADD COLUMN origin_sheet VARCHAR(200);
