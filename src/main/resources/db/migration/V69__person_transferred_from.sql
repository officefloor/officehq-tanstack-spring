-- The sheet a person was transferred from (their last transfer); null for anyone never transferred.
ALTER TABLE person ADD COLUMN transferred_from VARCHAR(100);
