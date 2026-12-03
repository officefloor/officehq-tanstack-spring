-- A person who arrived by a transfer keeps the id of the sheet they came from; null for anyone else.
ALTER TABLE person ADD COLUMN origin_sheet_id VARCHAR(255);
